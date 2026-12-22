package cloud.cholewa.data.waste.mapper;

import cloud.cholewa.data.waste.model.WasteCollectionEntity;
import cloud.cholewa.home.model.WasteCollection;
import org.mapstruct.Mapper;

//A collection day as the SDK model, with its marks (HAS-625). A mark not set is null, and the model leaves it out of
//the answer - a reader takes a missing mark as not set
@Mapper(componentModel = "spring")
public interface WasteCollectionMapper {

    WasteCollection toWasteCollection(WasteCollectionEntity entity);
}
