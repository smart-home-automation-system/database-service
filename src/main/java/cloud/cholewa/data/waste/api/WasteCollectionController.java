package cloud.cholewa.data.waste.api;

import cloud.cholewa.data.waste.model.WasteReminder;
import cloud.cholewa.data.waste.service.WasteCollectionService;
import cloud.cholewa.home.model.WasteCollection;
import cloud.cholewa.home.model.WasteCollectionEntry;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.time.LocalDate;
import java.util.List;

//The waste collection schedule (HAS-624), below the routed /household - reachable through the gateway, every method,
//like the rest of the household. Every date is written as 2027-01-11, said so on the parameter (the rule of the
//calendar: not the short form of the locale, not ISO.DATE, which drops an offset). The bodies are not @Valid - the
//service answers a refused one with INVALID_WASTE_SCHEDULE and the reason
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("household/waste")
public class WasteCollectionController {

    private static final String DATE = "yyyy-MM-dd";
    private static final String KIND = "kind must be advance or evening";

    private final WasteCollectionService wasteCollectionService;

    //the start included and the end not; a bound left out is the current year of the house
    @GetMapping("collections")
    Mono<ResponseEntity<List<WasteCollection>>> getCollections(
        @RequestParam(required = false) @DateTimeFormat(pattern = DATE) final LocalDate from,
        @RequestParam(required = false) @DateTimeFormat(pattern = DATE) final LocalDate to
    ) {
        return wasteCollectionService.collections(from, to)
            .map(ResponseEntity::ok);
    }

    //the whole year, written by the waste-schedule skill from the leaflet: the days left out are removed
    @PutMapping("schedule/{year}")
    Mono<ResponseEntity<Void>> replaceYear(
        @PathVariable final int year,
        @RequestBody final List<WasteCollectionEntry> days
    ) {
        return wasteCollectionService.replaceYear(year, days)
            .then(Mono.just(ResponseEntity.noContent().build()));
    }

    @PutMapping("collections/{date}")
    Mono<ResponseEntity<WasteCollection>> setDay(
        @PathVariable @DateTimeFormat(pattern = DATE) final LocalDate date,
        @RequestBody final WasteCollectionRequest request
    ) {
        return wasteCollectionService.setDay(date, request.fractions())
            .map(ResponseEntity::ok);
    }

    @DeleteMapping("collections/{date}")
    Mono<ResponseEntity<Void>> removeDay(@PathVariable @DateTimeFormat(pattern = DATE) final LocalDate date) {
        return wasteCollectionService.removeDay(date)
            .then(Mono.just(ResponseEntity.noContent().build()));
    }

    //HAS-625: the bins of the day are out, said by the member given (the dashboard, at once, no question). The member
    //must exist; the first confirmation stays
    @PutMapping("collections/{date}/put-out")
    Mono<ResponseEntity<Void>> putOut(
        @PathVariable @DateTimeFormat(pattern = DATE) final LocalDate date,
        @RequestParam final String member
    ) {
        return wasteCollectionService.putOut(date, member)
            .then(Mono.just(ResponseEntity.noContent().build()));
    }

    //the undo of a confirmation pressed by mistake; 204 also when nothing was confirmed
    @DeleteMapping("collections/{date}/put-out")
    Mono<ResponseEntity<Void>> undoPutOut(@PathVariable @DateTimeFormat(pattern = DATE) final LocalDate date) {
        return wasteCollectionService.undoPutOut(date)
            .then(Mono.just(ResponseEntity.noContent().build()));
    }

    //the mark of notification-service, once a reminder went: kind=advance or kind=evening, set once and kept
    @PutMapping("collections/{date}/reminded")
    Mono<ResponseEntity<Void>> markReminded(
        @PathVariable @DateTimeFormat(pattern = DATE) final LocalDate date,
        @RequestParam @Pattern(regexp = WasteReminder.VALUES, message = KIND) final String kind
    ) {
        return wasteCollectionService.reminded(date, WasteReminder.fromValue(kind))
            .then(Mono.just(ResponseEntity.noContent().build()));
    }
}
