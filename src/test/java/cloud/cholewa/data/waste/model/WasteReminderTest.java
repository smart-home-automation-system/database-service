package cloud.cholewa.data.waste.model;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WasteReminderTest {

    //the values notification-service sends, and the pattern of the parameter that lets them through
    @Test
    void should_read_the_values_of_the_api() {
        assertThat(WasteReminder.fromValue("advance")).isEqualTo(WasteReminder.ADVANCE);
        assertThat(WasteReminder.fromValue("evening")).isEqualTo(WasteReminder.EVENING);
        assertThat(Arrays.stream(WasteReminder.values()).map(WasteReminder::getValue).toList())
            .containsExactly("advance", "evening")
            .allMatch(value -> value.matches(WasteReminder.VALUES));
    }

    @Test
    void should_refuse_a_value_it_does_not_know() {
        assertThatThrownBy(() -> WasteReminder.fromValue("ADVANCE")).isInstanceOf(IllegalArgumentException.class);
    }
}
