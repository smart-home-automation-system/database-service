package cloud.cholewa.data.error;

//A list of waste reminder recipients the rules refuse (HAS-625) - a name of nobody, of a member switched off, a member
//named twice, a name missing, too many: INVALID_WASTE_RECIPIENTS, the reason with the name in the message (details)
public class InvalidWasteRecipientsException extends RuntimeException {

    public InvalidWasteRecipientsException(final String message) {
        super(message);
    }
}
