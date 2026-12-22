package cloud.cholewa.data.waste.service;

import cloud.cholewa.data.waste.repository.WasteRecipientRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

//Who the waste reminders go to (HAS-625, epic HAS-622): named members of the household only (owner, 2026-12-22). Read
//by notification-service, which sends the reminders, and by the dashboard, which shows the strip to a recipient. A
//recipient switched off later stays on the list - the reader decides what to do with one
@Slf4j
@Service
@RequiredArgsConstructor
public class WasteRecipientService {

    private final WasteRecipientRepository repository;
    private final Clock clock;

    //the names as the registry spells them now, in the order of the names
    public Mono<List<String>> recipients() {
        return repository.findNames().collectList();
    }

    //The list becomes the members named, whatever the case of the names; checked whole before the one statement
    //that writes it. The list as it is stored now
    public Mono<List<String>> replace(final List<String> names) {
        return Mono.fromRunnable(() -> WasteRecipientRules.checkNames(names))
            .then(Mono.defer(() -> repository.lookUp(names).collectList()))
            .doOnNext(WasteRecipientRules::checkMembers)
            .flatMap(members -> repository.replace(names, LocalDateTime.now(clock)))
            .then(Mono.defer(this::recipients))
            .doOnNext(stored -> log.info("Waste collection recipients replaced: {}", stored));
    }
}
