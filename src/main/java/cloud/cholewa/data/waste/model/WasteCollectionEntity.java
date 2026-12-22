package cloud.cholewa.data.waste.model;

import cloud.cholewa.home.model.WasteFraction;
import lombok.Builder;
import lombok.Value;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

//A collection day of the schedule (V28). The day itself is the key - there is no id to look up, and a day is
//stored at most once. The fractions are an array column of the constant names, in the order they were written. The
//marks (V29, HAS-625) are null until set, in the local time of the house
@Value
@Builder
@Table("waste_collections")
public class WasteCollectionEntity {

    @Id
    LocalDate date;
    List<WasteFraction> fractions;
    LocalDateTime createdAt;
    LocalDateTime putOutAt;
    String putOutBy;
    LocalDateTime advanceRemindedAt;
    LocalDateTime eveningRemindedAt;
}
