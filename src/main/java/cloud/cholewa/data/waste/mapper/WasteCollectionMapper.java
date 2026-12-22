package cloud.cholewa.data.waste.mapper;

import cloud.cholewa.data.waste.model.WasteCollectionEntity;
import cloud.cholewa.home.model.WasteCollection;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

//A collection day as the SDK model. The marks of the day are not stored yet (HAS-625 adds them), so they are left
//out of the answer - a reader takes a missing mark as unknown, never as "not done"
@Mapper(componentModel = "spring")
public interface WasteCollectionMapper {

    @Mapping(target = "putOutAt", ignore = true)
    @Mapping(target = "putOutBy", ignore = true)
    @Mapping(target = "advanceRemindedAt", ignore = true)
    @Mapping(target = "eveningRemindedAt", ignore = true)
    WasteCollection toWasteCollection(WasteCollectionEntity entity);
}
