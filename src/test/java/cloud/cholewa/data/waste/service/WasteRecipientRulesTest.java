package cloud.cholewa.data.waste.service;

import cloud.cholewa.data.error.InvalidWasteRecipientsException;
import cloud.cholewa.data.waste.repository.WasteRecipientRepository.NamedMember;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WasteRecipientRulesTest {

    @Test
    void should_take_an_empty_list_and_a_full_one() {
        assertThatCode(() -> WasteRecipientRules.checkNames(List.of())).doesNotThrowAnyException();
        assertThatCode(() -> WasteRecipientRules.checkNames(names(WasteRecipientRules.MAX_RECIPIENTS)))
            .doesNotThrowAnyException();
    }

    @Test
    void should_refuse_a_list_too_long() {
        final List<String> tooMany = names(WasteRecipientRules.MAX_RECIPIENTS + 1);

        assertThatThrownBy(() -> WasteRecipientRules.checkNames(tooMany))
            .isInstanceOf(InvalidWasteRecipientsException.class)
            .hasMessage("At most 20 recipients, the list has 21");
    }

    @Test
    void should_refuse_a_name_missing_or_blank() {
        final List<String> withNull = new ArrayList<>(Collections.singletonList(null));
        final List<String> blank = List.of("Anna", "  ");

        assertThatThrownBy(() -> WasteRecipientRules.checkNames(withNull)).hasMessage("A recipient has no name");
        assertThatThrownBy(() -> WasteRecipientRules.checkNames(blank)).hasMessage("A recipient has no name");
    }

    @Test
    void should_take_members_switched_on_each_once() {
        final List<NamedMember> members = List.of(
            new NamedMember("anna", "Anna", true), new NamedMember("Jan", "Jan", true));

        assertThatCode(() -> WasteRecipientRules.checkMembers(members)).doesNotThrowAnyException();
    }

    @Test
    void should_refuse_a_name_of_nobody_by_the_name_given() {
        final List<NamedMember> members = List.of(new NamedMember("Piotr", null, false));

        assertThatThrownBy(() -> WasteRecipientRules.checkMembers(members))
            .isInstanceOf(InvalidWasteRecipientsException.class)
            .hasMessage("No household member named [Piotr]");
    }

    @Test
    void should_refuse_a_member_switched_off() {
        final List<NamedMember> members = List.of(new NamedMember("ewa", "Ewa", false));

        assertThatThrownBy(() -> WasteRecipientRules.checkMembers(members)).hasMessage("[Ewa] is switched off");
    }

    //twice whatever the case: the registry spelling of both names is the same
    @Test
    void should_refuse_a_member_named_twice() {
        final List<NamedMember> members = List.of(
            new NamedMember("Jan", "Jan", true), new NamedMember("JAN", "Jan", true));

        assertThatThrownBy(() -> WasteRecipientRules.checkMembers(members)).hasMessage("[Jan] is listed twice");
    }

    private static List<String> names(final int count) {
        return IntStream.range(0, count).mapToObj(index -> "Member " + index).toList();
    }
}
