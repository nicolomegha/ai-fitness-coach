package com.aifitness.fitness;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import com.aifitness.auth.User;
import com.aifitness.auth.UserRepository;
import com.aifitness.measurements.BodyMeasurement;
import com.aifitness.measurements.BodyMeasurementRepository;

@ExtendWith(MockitoExtension.class)
class FitnessProfileServiceTest {

    @Mock
    private FitnessProfileRepository profiles;

    @Mock
    private UserRepository users;

    @Mock
    private BodyMeasurementRepository measurements;

    private static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    private FitnessProfileService service;

    @BeforeEach
    void setUp() {
        service = new FitnessProfileService(profiles, users, measurements, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void recordsWeightAsMeasurementWhenUserHasNone() {
        UUID userId = UUID.randomUUID();
        FitnessProfile existing = new FitnessProfile(new User("fitness@example.com", "hashed-password"));
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(existing));
        when(profiles.saveAndFlush(existing)).thenReturn(existing);
        when(measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId)).thenReturn(Optional.empty());

        service.saveProfile(userId, request(new BigDecimal("78.50")));

        ArgumentCaptor<BodyMeasurement> saved = ArgumentCaptor.forClass(BodyMeasurement.class);
        verify(measurements).save(saved.capture());
        assertEquals(userId, saved.getValue().getUserId());
        assertEquals(NOW, saved.getValue().getMeasuredAt());
        assertEquals(new BigDecimal("78.50"), saved.getValue().getWeightKg());
    }

    @Test
    void doesNotRecordWeightWhenUnchangedFromLatestMeasurement() {
        UUID userId = UUID.randomUUID();
        FitnessProfile existing = new FitnessProfile(new User("fitness@example.com", "hashed-password"));
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(existing));
        when(profiles.saveAndFlush(existing)).thenReturn(existing);
        when(measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId)).thenReturn(Optional.of(
            new BodyMeasurement(userId, NOW.minusSeconds(86400), new BigDecimal("78.5"), null, null, null)
        ));

        // 78.50 e 78.5 sono lo stesso peso.
        service.saveProfile(userId, request(new BigDecimal("78.50")));

        verify(measurements, never()).save(any());
    }

    @Test
    void recordsWeightWhenDifferentFromLatestMeasurement() {
        UUID userId = UUID.randomUUID();
        FitnessProfile existing = new FitnessProfile(new User("fitness@example.com", "hashed-password"));
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(existing));
        when(profiles.saveAndFlush(existing)).thenReturn(existing);
        when(measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId)).thenReturn(Optional.of(
            new BodyMeasurement(userId, NOW.minusSeconds(86400), new BigDecimal("80.00"), null, null, null)
        ));

        service.saveProfile(userId, request(new BigDecimal("78.50")));

        verify(measurements).save(any(BodyMeasurement.class));
    }

    private static FitnessProfileRequest request(BigDecimal weight) {
        return new FitnessProfileRequest(178, weight, LocalDate.of(1995, 6, 15), "MUSCLE_GAIN", "INTERMEDIATE", 4, "MALE", "SEDENTARY");
    }

    @Test
    void createsProfileWhenUserHasNoExistingProfile() {

        UUID userId = UUID.randomUUID();

        User user = new User(
                "fitness@example.com",
                "hashed-password"
        );

        FitnessProfileRequest request
                = new FitnessProfileRequest(
                        178,
                        new BigDecimal("78.50"),
                        LocalDate.of(1995, 6, 15),
                        "MUSCLE_GAIN",
                        "INTERMEDIATE",
                        4,
                        "MALE",
                        "SEDENTARY"
                );

        when(profiles.findByUser_Id(userId))
                .thenReturn(Optional.empty());

        when(users.findById(userId))
                .thenReturn(Optional.of(user));

        when(profiles.saveAndFlush(any(FitnessProfile.class)))
                .thenAnswer(invocation -> {
                    FitnessProfile profile
                            = invocation.getArgument(0);

                    return profile;
                });

        FitnessProfileResponse response
                = service.saveProfile(userId, request);

        ArgumentCaptor<FitnessProfile> captor
                = ArgumentCaptor.forClass(FitnessProfile.class);

        verify(profiles).saveAndFlush(captor.capture());

        FitnessProfile savedProfile = captor.getValue();

        assertSame(user, savedProfile.getUser());

        assertEquals(
                178,
                savedProfile.getHeightCm()
        );

        assertEquals(
                0,
                new BigDecimal("78.50")
                        .compareTo(savedProfile.getWeightKg())
        );

        assertEquals(
                LocalDate.of(1995, 6, 15),
                savedProfile.getBirthDate()
        );

        assertEquals(
                "MUSCLE_GAIN",
                savedProfile.getFitnessGoal()
        );

        assertEquals(
                "INTERMEDIATE",
                savedProfile.getExperienceLevel()
        );

        assertEquals(
                4,
                savedProfile.getTrainingDaysPerWeek()
        );

        assertEquals(
                "MUSCLE_GAIN",
                response.fitnessGoal()
        );

        verify(profiles).findByUser_Id(userId);
        verify(users).findById(userId);

        verify(profiles, times(1))
                .saveAndFlush(any(FitnessProfile.class));
    }

    @Test
    void updatesExistingProfileWithoutCreatingAnother() {

        UUID userId = UUID.randomUUID();

        User user = new User(
                "fitness@example.com",
                "hashed-password"
        );

        FitnessProfile existingProfile
                = new FitnessProfile(user);

        existingProfile.setHeightCm(178);
        existingProfile.setWeightKg(
                new BigDecimal("78.50")
        );
        existingProfile.setBirthDate(
                LocalDate.of(1995, 6, 15)
        );
        existingProfile.setFitnessGoal("MAINTENANCE");
        existingProfile.setExperienceLevel("BEGINNER");
        existingProfile.setTrainingDaysPerWeek(3);

        FitnessProfileRequest request
                = new FitnessProfileRequest(
                        180,
                        new BigDecimal("82.00"),
                        LocalDate.of(1995, 6, 15),
                        "MUSCLE_GAIN",
                        "INTERMEDIATE",
                        4,
                        "MALE",
                        "SEDENTARY"
                );

        when(profiles.findByUser_Id(userId))
                .thenReturn(Optional.of(existingProfile));

        when(profiles.saveAndFlush(existingProfile))
                .thenReturn(existingProfile);

        FitnessProfileResponse response
                = service.saveProfile(userId, request);

        // Il service deve riutilizzare lo stesso profilo.
        verify(profiles).saveAndFlush(
                same(existingProfile)
        );

        // Non deve recuperare un nuovo utente.
        verifyNoInteractions(users);

        // Il proprietario deve rimanere invariato.
        assertSame(
                user,
                existingProfile.getUser()
        );

        // Verifica i nuovi dati.
        assertEquals(
                180,
                existingProfile.getHeightCm()
        );

        assertEquals(
                0,
                new BigDecimal("82.00")
                        .compareTo(existingProfile.getWeightKg())
        );

        assertEquals(
                "MUSCLE_GAIN",
                existingProfile.getFitnessGoal()
        );

        assertEquals(
                "INTERMEDIATE",
                existingProfile.getExperienceLevel()
        );

        assertEquals(
                4,
                existingProfile.getTrainingDaysPerWeek()
        );

        // Verifica il DTO restituito.
        assertEquals(
                180,
                response.heightCm()
        );

        assertEquals(
                "MUSCLE_GAIN",
                response.fitnessGoal()
        );

        verify(profiles, times(1))
                .findByUser_Id(userId);

        verify(profiles, times(1))
                .saveAndFlush(existingProfile);
    }

    @Test
    void rejectsProfileCreationWhenUserDoesNotExist() {

        UUID userId = UUID.randomUUID();

        FitnessProfileRequest request
                = new FitnessProfileRequest(
                        178,
                        new BigDecimal("78.50"),
                        LocalDate.of(1995, 6, 15),
                        "MUSCLE_GAIN",
                        "INTERMEDIATE",
                        4,
                        "MALE",
                        "SEDENTARY"
                );

        // L'utente non possiede un profilo.
        when(profiles.findByUser_Id(userId))
                .thenReturn(Optional.empty());

        // L'utente non esiste nel database.
        when(users.findById(userId))
                .thenReturn(Optional.empty());

        // Il service deve rifiutare l'operazione.
        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> service.saveProfile(userId, request)
                );

        // Verifica il messaggio dell'eccezione.
        assertEquals(
                "User not found",
                exception.getMessage()
        );

        // Verifica le interrogazioni effettuate.
        verify(profiles).findByUser_Id(userId);
        verify(users).findById(userId);

        // Nessun profilo deve essere salvato.
        verify(profiles, never())
                .saveAndFlush(any(FitnessProfile.class));
    }

    @Test
    void rejectsNullUserIdWithoutAccessingDatabase() {

        FitnessProfileRequest request
                = new FitnessProfileRequest(
                        178,
                        new BigDecimal("78.50"),
                        LocalDate.of(1995, 6, 15),
                        "MUSCLE_GAIN",
                        "INTERMEDIATE",
                        4,
                        "MALE",
                        "SEDENTARY"
                );

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> service.saveProfile(null, request)
                );

        assertEquals(
                "User ID cannot be null",
                exception.getMessage()
        );

        verifyNoInteractions(profiles, users);
    }

    @Test
    void rejectsNullRequestWithoutAccessingDatabase() {

        UUID userId = UUID.randomUUID();

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> service.saveProfile(userId, null)
                );

        assertEquals(
                "Fitness profile request cannot be null",
                exception.getMessage()
        );

        verifyNoInteractions(profiles, users);
    }

    @Test
    void findsExistingProfile() {

        UUID userId = UUID.randomUUID();

        FitnessProfile profile = new FitnessProfile(
                new User("fitness@example.com", "hashed-password")
        );
        profile.setHeightCm(178);
        profile.setFitnessGoal("MAINTENANCE");

        when(profiles.findByUser_Id(userId))
                .thenReturn(Optional.of(profile));

        Optional<FitnessProfileResponse> response
                = service.findProfile(userId);

        assertTrue(response.isPresent());
        assertEquals(178, response.get().heightCm());
        assertEquals("MAINTENANCE", response.get().fitnessGoal());
        verifyNoInteractions(users);
    }

    @Test
    void returnsEmptyWhenUserHasNoProfile() {

        UUID userId = UUID.randomUUID();

        when(profiles.findByUser_Id(userId))
                .thenReturn(Optional.empty());

        assertTrue(service.findProfile(userId).isEmpty());
    }

    @Test
    void findRejectsNullUserIdWithoutAccessingDatabase() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.findProfile(null)
        );

        verifyNoInteractions(profiles, users);
    }

}
