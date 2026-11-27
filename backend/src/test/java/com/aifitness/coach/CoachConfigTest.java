package com.aifitness.coach;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Il passaggio tra coach gratuito e Claude avviene solo da configurazione. */
class CoachConfigTest {

    private final CoachConfig config = new CoachConfig();

    @Test
    void autoWithoutKeyUsesFreeRules() {
        assertInstanceOf(RuleBasedCoachClient.class, config.coachClient("auto", ""));
    }

    @Test
    void autoWithKeyUsesClaude() {
        assertInstanceOf(AnthropicCoachClient.class, config.coachClient("auto", "sk-ant-test-non-valida"));
    }

    @Test
    void rulesCanBeForcedEvenWithKey() {
        assertInstanceOf(RuleBasedCoachClient.class, config.coachClient("rules", "sk-ant-test-non-valida"));
    }

    @Test
    void anthropicWithoutKeyFailsAtStartup() {
        assertThrows(IllegalStateException.class, () -> config.coachClient("anthropic", " "));
    }

    @Test
    void unknownProviderFailsAtStartup() {
        assertThrows(IllegalStateException.class, () -> config.coachClient("gratis", ""));
    }
}
