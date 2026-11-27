package com.aifitness.measurements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.aifitness.auth.User;
import com.aifitness.auth.UserRepository;
import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.measurements.MeasurementTrendResponse.MetricTrend;

@ExtendWith(MockitoExtension.class)
class MeasurementServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    @Mock
    private BodyMeasurementRepository measurements;

    @Mock
    private UserRepository users;

    @Mock
    private FitnessProfileRepository profiles;

    private MeasurementService service;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new MeasurementService(measurements, profiles, users, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void newLatestWeightUpdatesProfileWeight() {
        FitnessProfile profile = profileWithWeight("80.00");
        when(users.existsById(userId)).thenReturn(true);
        when(measurements.saveAndFlush(any(BodyMeasurement.class))).thenAnswer(i -> i.getArgument(0));
        when(measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId))
            .thenReturn(Optional.of(measurement(NOW, "77.40", null)));
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile));

        service.create(userId, new MeasurementRequest(null, new BigDecimal("77.40"), null, null, null));

        assertEquals(new BigDecimal("77.40"), profile.getWeightKg());
    }

    @Test
    void backdatedWeightKeepsProfileOnLatestMeasurement() {
        FitnessProfile profile = profileWithWeight("77.40");
        when(users.existsById(userId)).thenReturn(true);
        when(measurements.saveAndFlush(any(BodyMeasurement.class))).thenAnswer(i -> i.getArgument(0));
        // L'ultima misurazione resta quella di oggi, non quella retrodatata appena inserita.
        when(measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId))
            .thenReturn(Optional.of(measurement(NOW, "77.40", null)));
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile));

        service.create(userId, new MeasurementRequest(NOW.minus(Duration.ofDays(30)), new BigDecimal("82.00"), null, null, null));

        assertEquals(new BigDecimal("77.40"), profile.getWeightKg());
    }

    @Test
    void measurementWithoutWeightDoesNotTouchProfile() {
        when(users.existsById(userId)).thenReturn(true);
        when(measurements.saveAndFlush(any(BodyMeasurement.class))).thenAnswer(i -> i.getArgument(0));

        service.create(userId, new MeasurementRequest(null, null, new BigDecimal("85.00"), null, null));

        verifyNoInteractions(profiles);
    }

    @Test
    void deletingLatestWeightRevertsProfileToPreviousMeasurement() {
        UUID id = UUID.randomUUID();
        FitnessProfile profile = profileWithWeight("76.00");
        when(measurements.findByIdAndUserId(id, userId)).thenReturn(Optional.of(measurement(NOW, "76.00", null)));
        when(measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId))
            .thenReturn(Optional.of(measurement(NOW.minus(Duration.ofDays(7)), "77.00", null)));
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile));

        service.delete(userId, id);

        assertEquals(new BigDecimal("77.00"), profile.getWeightKg());
    }

    private static FitnessProfile profileWithWeight(String weight) {
        FitnessProfile profile = new FitnessProfile(new User("fitness@example.com", "hashed-password"));
        profile.setWeightKg(new BigDecimal(weight));
        return profile;
    }

    @Test
    void createsMeasurementWithCurrentTimeWhenMeasuredAtIsMissing() {
        when(users.existsById(userId)).thenReturn(true);
        when(measurements.saveAndFlush(any(BodyMeasurement.class))).thenAnswer(i -> i.getArgument(0));

        MeasurementResponse response = service.create(
            userId, new MeasurementRequest(null, new BigDecimal("76.20"), null, null, null)
        );

        ArgumentCaptor<BodyMeasurement> saved = ArgumentCaptor.forClass(BodyMeasurement.class);
        verify(measurements).saveAndFlush(saved.capture());
        assertEquals(userId, saved.getValue().getUserId());
        assertEquals(NOW, saved.getValue().getMeasuredAt());
        assertEquals(new BigDecimal("76.20"), response.weightKg());
        assertNull(response.waistCm());
    }

    @Test
    void keepsMeasuredAtFromThePast() {
        Instant lastWeek = NOW.minus(Duration.ofDays(7));
        when(users.existsById(userId)).thenReturn(true);
        when(measurements.saveAndFlush(any(BodyMeasurement.class))).thenAnswer(i -> i.getArgument(0));

        MeasurementResponse response = service.create(
            userId, new MeasurementRequest(lastWeek, null, new BigDecimal("82.00"), null, null)
        );

        assertEquals(lastWeek, response.measuredAt());
    }

    @Test
    void acceptsSmallClientClockSkew() {
        when(users.existsById(userId)).thenReturn(true);
        when(measurements.saveAndFlush(any(BodyMeasurement.class))).thenAnswer(i -> i.getArgument(0));

        service.create(userId, new MeasurementRequest(NOW.plusSeconds(60), new BigDecimal("76.00"), null, null, null));

        verify(measurements).saveAndFlush(any(BodyMeasurement.class));
    }

    @Test
    void rejectsMeasuredAtInTheFuture() {
        MeasurementRequest request = new MeasurementRequest(
            NOW.plus(Duration.ofHours(1)), new BigDecimal("76.00"), null, null, null
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.create(userId, request));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(measurements, never()).saveAndFlush(any());
    }

    @Test
    void returnsNotFoundWhenUserNoLongerExists() {
        when(users.existsById(userId)).thenReturn(false);

        ResponseStatusException ex = assertThrows(
            ResponseStatusException.class,
            () -> service.create(userId, new MeasurementRequest(null, new BigDecimal("76.00"), null, null, null))
        );

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verify(measurements, never()).saveAndFlush(any());
    }

    @Test
    void listsMostRecentFirstWithLimit() {
        BodyMeasurement recent = measurement(NOW, "76.00", null);
        when(measurements.findByUserIdOrderByMeasuredAtDesc(userId, PageRequest.of(0, 10)))
            .thenReturn(List.of(recent));

        List<MeasurementResponse> result = service.list(userId, 10);

        assertEquals(1, result.size());
        assertEquals(NOW, result.get(0).measuredAt());
    }

    @Test
    void computesTrendPerMetricIgnoringMissingValues() {
        Instant d20 = NOW.minus(Duration.ofDays(20));
        Instant d10 = NOW.minus(Duration.ofDays(10));
        Instant d1 = NOW.minus(Duration.ofDays(1));
        when(measurements.findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(userId, NOW.minus(Duration.ofDays(30))))
            .thenReturn(List.of(
                measurement(d20, "80.00", "90.00"),
                measurement(d10, "78.50", null),
                measurement(d1, null, "87.00")
            ));

        MeasurementTrendResponse trend = service.trend(userId, 30);

        assertEquals(30, trend.days());
        MetricTrend weight = trend.weightKg();
        assertEquals(new BigDecimal("80.00"), weight.start());
        assertEquals(new BigDecimal("78.50"), weight.latest());
        assertEquals(new BigDecimal("-1.50"), weight.change());
        assertEquals(d10, weight.latestAt());
        assertEquals(2, weight.count());

        MetricTrend waist = trend.waistCm();
        assertEquals(new BigDecimal("-3.00"), waist.change());
        assertEquals(d1, waist.latestAt());

        assertNull(trend.hipCm());
        assertNull(trend.chestCm());
    }

    @Test
    void trendWithSingleValueHasZeroChange() {
        when(measurements.findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(any(), any()))
            .thenReturn(List.of(measurement(NOW, "76.00", null)));

        MetricTrend weight = service.trend(userId, 7).weightKg();

        assertEquals(0, BigDecimal.ZERO.compareTo(weight.change()));
        assertEquals(1, weight.count());
    }

    @Test
    void deletesOwnMeasurement() {
        UUID id = UUID.randomUUID();
        BodyMeasurement own = measurement(NOW, "76.00", null);
        when(measurements.findByIdAndUserId(id, userId)).thenReturn(Optional.of(own));

        service.delete(userId, id);

        verify(measurements).delete(own);
    }

    @Test
    void deletingSomeoneElsesMeasurementReturnsNotFound() {
        UUID id = UUID.randomUUID();
        when(measurements.findByIdAndUserId(id, userId)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service.delete(userId, id));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verify(measurements, never()).delete(any());
    }

    private BodyMeasurement measurement(Instant at, String weight, String waist) {
        return new BodyMeasurement(
            userId,
            at,
            weight == null ? null : new BigDecimal(weight),
            waist == null ? null : new BigDecimal(waist),
            null,
            null
        );
    }
}
