package cloud.cholewa.data.waste.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

//binds household.waste.* (HAS-624) and gives the schedule the clock of the house - a fixed one in the tests
@Configuration
@EnableConfigurationProperties(WasteProperties.class)
public class WasteConfig {

    @Bean
    Clock wasteClock(final WasteProperties properties) {
        return Clock.system(properties.zone());
    }
}
