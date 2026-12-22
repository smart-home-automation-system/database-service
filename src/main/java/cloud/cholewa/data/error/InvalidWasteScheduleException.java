package cloud.cholewa.data.error;

//A waste collection schedule the rules refuse (HAS-624) - a day outside its year, a day listed twice, a day without a
//fraction or with one twice, too many days: INVALID_WASTE_SCHEDULE, the reason in the message (details)
public class InvalidWasteScheduleException extends RuntimeException {

    public InvalidWasteScheduleException(final String message) {
        super(message);
    }
}
