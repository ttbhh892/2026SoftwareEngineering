package com.campus.animal.animal.infrastructure;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.function.LongSupplier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AnimalConfiguration {
    @Bean("animalClock") Clock animalClock() { return Clock.systemUTC(); }
    @Bean("animalIds") LongSupplier animalIds() {
        // Match the existing account API: numeric IDs must survive JavaScript JSON round trips.
        SecureRandom random = new SecureRandom();
        return () -> random.nextLong(1, 1L << 53);
    }
}
