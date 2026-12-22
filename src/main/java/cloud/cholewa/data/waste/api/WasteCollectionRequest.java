package cloud.cholewa.data.waste.api;

import cloud.cholewa.home.model.WasteFraction;

import java.util.List;

//What a client says of one collection day it sets (HAS-624): what is collected. The day is in the path. No model of
//the SDK - WasteCollectionEntry, the day of a whole year, carries its date as well (owner, 2026-12-22: a record of
//this service, like DayOffRequest of the calendar). Not @Valid: WasteScheduleRules checks the fractions and answers
//INVALID_WASTE_SCHEDULE with the reason, as for a year
public record WasteCollectionRequest(List<WasteFraction> fractions) {
}
