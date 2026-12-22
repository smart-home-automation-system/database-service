package cloud.cholewa.data.error;

import java.time.LocalDate;

//a day that is no collection day of the stored schedule (HAS-624): NOT_FOUND_WASTE_COLLECTION
public class WasteCollectionNotFoundException extends RuntimeException {

    private WasteCollectionNotFoundException(final String message) {
        super(message);
    }

    public static WasteCollectionNotFoundException forDate(final LocalDate date) {
        return new WasteCollectionNotFoundException("No waste collection is stored for: " + date);
    }
}
