package com.aifitness.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Attività periodiche (es. pulizia dei token di sessione scaduti). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
