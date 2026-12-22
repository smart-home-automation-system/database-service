package cloud.cholewa.data.waste.config;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.ZoneId;

//The zone of the house (HAS-624): the year a read of the schedule defaults to is the year of the house, not of the
//pod, which runs in UTC - between 23:00 and midnight of 31 December the two disagree. Given in the shared document
@Validated
@ConfigurationProperties("household.waste")
public record WasteProperties(
    @NotNull
    ZoneId zone
) {
}
