
package com.aifitness.fitness;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.aifitness.auth.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "fitness_profiles")
public class FitnessProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "user_id",
        nullable = false,
        unique = true
    )
    private User user;

    @Column(name = "height_cm", nullable = false)
    private Integer heightCm;

    @Column(name = "weight_kg", nullable = false, precision = 5, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;

    @Column(name = "fitness_goal", nullable = false, length = 30)
    private String fitnessGoal;

    @Column(name = "experience_level", nullable = false, length = 30)
    private String experienceLevel;

    @Column(name = "training_days_per_week", nullable = false)
    private Integer trainingDaysPerWeek;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Sesso biologico (MALE/FEMALE): serve alla formula del metabolismo basale. */
    @Column(name = "sex", length = 10)
    private String sex;

    /** Attività quotidiana esclusi gli allenamenti: SEDENTARY, LIGHT, ACTIVE, VERY_ACTIVE. */
    @Column(name = "activity_level", length = 20)
    private String activityLevel;

    /** OMNIVORE, PESCATARIAN, VEGETARIAN, VEGAN. */
    @Column(name = "diet_type", nullable = false, length = 20)
    private String dietType = "OMNIVORE";

    /** Codici separati da virgola (LACTOSE, GLUTEN, NUTS, EGGS, FISH, SHELLFISH, SOY); vuoto se nessuno. */
    @Column(name = "excluded_foods", nullable = false, length = 100)
    private String excludedFoods = "";

    @Column(name = "meals_per_day", nullable = false)
    private Integer mealsPerDay = 4;

    public String getDietType() {
        return dietType;
    }

    public void setDietType(String dietType) {
        this.dietType = dietType;
    }

    public java.util.List<String> getExcludedFoods() {
        return excludedFoods == null || excludedFoods.isBlank() ? java.util.List.of()
            : java.util.List.of(excludedFoods.split(","));
    }

    public void setExcludedFoods(java.util.List<String> codes) {
        this.excludedFoods = codes == null ? "" : String.join(",", new java.util.TreeSet<>(codes));
    }

    public Integer getMealsPerDay() {
        return mealsPerDay;
    }

    public void setMealsPerDay(Integer mealsPerDay) {
        this.mealsPerDay = mealsPerDay;
    }

    public String getSex() {
        return sex;
    }

    public void setSex(String sex) {
        this.sex = sex;
    }

    public String getActivityLevel() {
        return activityLevel;
    }

    public void setActivityLevel(String activityLevel) {
        this.activityLevel = activityLevel;
    }

    protected FitnessProfile() {
        // Richiesto da JPA
    }

    public FitnessProfile(User user) {
        if (user == null) {
            throw new IllegalArgumentException(
                "User cannot be null"
            );
        }

        this.user = user;
    }

    public UUID getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public Integer getHeightCm() {
        return heightCm;
    }

    public void setHeightCm(Integer heightCm) {
        this.heightCm = heightCm;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public void setWeightKg(BigDecimal weightKg) {
        this.weightKg = weightKg;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public void setBirthDate(LocalDate birthDate) {
        this.birthDate = birthDate;
    }

    public String getFitnessGoal() {
        return fitnessGoal;
    }

    public void setFitnessGoal(String fitnessGoal) {
        this.fitnessGoal = fitnessGoal;
    }

    public String getExperienceLevel() {
        return experienceLevel;
    }

    public void setExperienceLevel(String experienceLevel) {
        this.experienceLevel = experienceLevel;
    }

    public Integer getTrainingDaysPerWeek() {
        return trainingDaysPerWeek;
    }

    public void setTrainingDaysPerWeek(
        Integer trainingDaysPerWeek
    ) {
        this.trainingDaysPerWeek = trainingDaysPerWeek;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    
    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();

        if (createdAt == null) {
            createdAt = now;
        }

        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

}
