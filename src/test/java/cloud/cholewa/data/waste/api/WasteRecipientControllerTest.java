package cloud.cholewa.data.waste.api;

import cloud.cholewa.data.config.ExceptionHandlerConfig;
import cloud.cholewa.data.error.InvalidWasteRecipientsException;
import cloud.cholewa.data.waste.service.WasteRecipientService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webflux.test.autoconfigure.WebFluxTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Import(ExceptionHandlerConfig.class)
@WebFluxTest(controllers = WasteRecipientController.class)
class WasteRecipientControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private WasteRecipientService wasteRecipientService;

    @Test
    void should_return_the_recipients_as_a_list_of_names() {
        when(wasteRecipientService.recipients()).thenReturn(Mono.just(List.of("Anna", "Jan")));

        webTestClient.get()
            .uri("/household/waste/recipients")
            .exchange()
            .expectStatus().isOk()
            .expectBody().json("[\"Anna\", \"Jan\"]", JsonCompareMode.STRICT);
    }

    @Test
    void should_replace_the_recipients_and_answer_them_as_stored() {
        when(wasteRecipientService.replace(List.of("anna", "Jan"))).thenReturn(Mono.just(List.of("Anna", "Jan")));

        webTestClient.put()
            .uri("/household/waste/recipients")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("[\"anna\", \"Jan\"]")
            .exchange()
            .expectStatus().isOk()
            .expectBody().json("[\"Anna\", \"Jan\"]", JsonCompareMode.STRICT);

        verify(wasteRecipientService).replace(List.of("anna", "Jan"));
    }

    //the name of the code is what the dashboard words; the name refused goes with it
    @Test
    void should_answer_a_refused_list_with_its_code_and_the_name() {
        when(wasteRecipientService.replace(any()))
            .thenReturn(Mono.error(new InvalidWasteRecipientsException("No household member named [Piotr]")));

        webTestClient.put()
            .uri("/household/waste/recipients")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("[\"Piotr\"]")
            .exchange()
            .expectStatus().isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].code").isEqualTo("INVALID_WASTE_RECIPIENTS")
            .jsonPath("$.errors[0].details").isEqualTo("No household member named [Piotr]");
    }

    @Test
    void should_refuse_a_body_that_is_no_list_before_the_service_is_asked() {
        webTestClient.put()
            .uri("/household/waste/recipients")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue("{\"names\": [\"Anna\"]}")
            .exchange()
            .expectStatus().isBadRequest();

        verifyNoInteractions(wasteRecipientService);
    }
}
