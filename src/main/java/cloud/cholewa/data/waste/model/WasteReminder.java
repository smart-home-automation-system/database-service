package cloud.cholewa.data.waste.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

//The two reminders of a collection day (HAS-625), each sent once by notification-service and marked here: the advance
//one, to plan the weekend, and the evening one the day before. The value is what the API takes (?kind=advance)
@Getter
@RequiredArgsConstructor
public enum WasteReminder {

    ADVANCE("advance"),
    EVENING("evening");

    //the values the API takes, for the constraint of the parameter
    public static final String VALUES = "advance|evening";

    private final String value;

    //the parameter is checked against VALUES before it gets here
    public static WasteReminder fromValue(final String value) {
        return Arrays.stream(values())
            .filter(reminder -> reminder.value.equals(value))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown waste reminder: " + value));
    }
}
