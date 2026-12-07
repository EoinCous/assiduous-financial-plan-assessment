package com.financialplanner.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.financialplanner.common.ApiResponse;
import org.junit.jupiter.api.Test;

class HealthControllerTest {

    private final HealthController healthController = new HealthController();

    @Test
    void healthReturnsSuccessfulUpStatus() {
        ApiResponse<HealthController.HealthStatus> response = healthController.health();

        assertThat(response.success()).isTrue();
        assertThat(response.data().status()).isEqualTo("UP");
        assertThat(response.error()).isNull();
        assertThat(response.timestamp()).isNotNull();
    }
}
