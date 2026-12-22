package cloud.cholewa.data.waste.api;

import cloud.cholewa.data.waste.service.WasteRecipientService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.List;

//The recipients of the waste reminders (HAS-625), below the routed /household - reachable through the gateway, every
//method, like the rest of the household. A list of member names; the body is not @Valid - the service answers a
//refused one with INVALID_WASTE_RECIPIENTS and the name
@RestController
@RequiredArgsConstructor
@RequestMapping("household/waste/recipients")
public class WasteRecipientController {

    private final WasteRecipientService wasteRecipientService;

    @GetMapping
    Mono<ResponseEntity<List<String>>> getRecipients() {
        return wasteRecipientService.recipients().map(ResponseEntity::ok);
    }

    //replaces the list whole; an empty list reminds nobody
    @PutMapping
    Mono<ResponseEntity<List<String>>> replaceRecipients(@RequestBody final List<String> names) {
        return wasteRecipientService.replace(names).map(ResponseEntity::ok);
    }
}
