package com.aifitness.measurements;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.aifitness.auth.UserRepository;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.measurements.MeasurementTrendResponse.MetricTrend;

@Service
public class MeasurementService {

    /** Tolleranza per orologi del client leggermente avanti rispetto al server. */
    static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    private final BodyMeasurementRepository measurements;
    private final FitnessProfileRepository profiles;
    private final UserRepository users;
    private final Clock clock;

    public MeasurementService(
            BodyMeasurementRepository measurements,
            FitnessProfileRepository profiles,
            UserRepository users,
            Clock clock
    ) {
        this.measurements = measurements;
        this.profiles = profiles;
        this.users = users;
        this.clock = clock;
    }

    @Transactional
    public MeasurementResponse create(UUID userId, MeasurementRequest request) {
        requireUserId(userId);
        if (request == null) {
            throw new IllegalArgumentException("Measurement request cannot be null");
        }

        Instant now = clock.instant();
        Instant measuredAt = request.measuredAt() != null ? request.measuredAt() : now;
        if (measuredAt.isAfter(now.plus(CLOCK_SKEW))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "measuredAt cannot be in the future");
        }

        // Token ancora valido ma utente eliminato: evita un errore 500 sulla foreign key.
        if (!users.existsById(userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }

        BodyMeasurement saved = measurements.saveAndFlush(new BodyMeasurement(
            userId,
            measuredAt,
            request.weightKg(),
            request.waistCm(),
            request.hipCm(),
            request.chestCm()
        ));
        if (saved.getWeightKg() != null) {
            syncProfileWeight(userId);
        }
        return MeasurementResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<MeasurementResponse> list(UUID userId, int limit) {
        requireUserId(userId);
        return measurements
            .findByUserIdOrderByMeasuredAtDesc(userId, PageRequest.of(0, limit))
            .stream()
            .map(MeasurementResponse::from)
            .toList();
    }

    @Transactional(readOnly = true)
    public MeasurementTrendResponse trend(UUID userId, int days) {
        requireUserId(userId);
        Instant from = clock.instant().minus(Duration.ofDays(days));
        List<BodyMeasurement> inPeriod = measurements
            .findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(userId, from);

        return new MeasurementTrendResponse(
            days,
            from,
            trendOf(inPeriod, BodyMeasurement::getWeightKg),
            trendOf(inPeriod, BodyMeasurement::getWaistCm),
            trendOf(inPeriod, BodyMeasurement::getHipCm),
            trendOf(inPeriod, BodyMeasurement::getChestCm)
        );
    }

    /** Elimina una misurazione dell'utente; 404 se non esiste o appartiene a un altro utente. */
    @Transactional
    public void delete(UUID userId, UUID measurementId) {
        requireUserId(userId);
        BodyMeasurement measurement = measurements
            .findByIdAndUserId(measurementId, userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Measurement not found"));
        measurements.delete(measurement);
        measurements.flush();
        if (measurement.getWeightKg() != null) {
            syncProfileWeight(userId);
        }
    }

    /**
     * Il peso del profilo segue l'ultima misurazione con il peso (la fonte di verità sono le misurazioni).
     * Una misurazione retrodatata non cambia il peso attuale; se non resta nessuna misurazione con il peso,
     * il profilo conserva l'ultimo valore noto.
     */
    private void syncProfileWeight(UUID userId) {
        measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId).ifPresent(latest ->
            profiles.findByUser_Id(userId).ifPresent(profile -> {
                if (profile.getWeightKg() == null || profile.getWeightKg().compareTo(latest.getWeightKg()) != 0) {
                    profile.setWeightKg(latest.getWeightKg());
                }
            })
        );
    }

    /** {@code chronological} deve essere ordinata dalla più vecchia alla più recente. */
    static MetricTrend trendOf(List<BodyMeasurement> chronological, Function<BodyMeasurement, BigDecimal> metric) {
        BodyMeasurement first = null;
        BodyMeasurement last = null;
        int count = 0;
        for (BodyMeasurement m : chronological) {
            if (metric.apply(m) == null) continue;
            if (first == null) first = m;
            last = m;
            count++;
        }
        if (first == null) {
            return null;
        }
        BigDecimal start = metric.apply(first);
        BigDecimal latest = metric.apply(last);
        return new MetricTrend(start, first.getMeasuredAt(), latest, last.getMeasuredAt(), latest.subtract(start), count);
    }

    private static void requireUserId(UUID userId) {
        if (userId == null) {
            throw new IllegalArgumentException("User ID cannot be null");
        }
    }
}
