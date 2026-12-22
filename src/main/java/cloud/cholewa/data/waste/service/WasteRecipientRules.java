package cloud.cholewa.data.waste.service;

import cloud.cholewa.data.error.InvalidWasteRecipientsException;
import cloud.cholewa.data.waste.repository.WasteRecipientRepository.NamedMember;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

//What a list of recipients written to this service must be (HAS-625): named members of the household, switched on,
//each once. A refusal is 400 INVALID_WASTE_RECIPIENTS with the name in details, which the dashboard words. The body is
//checked first, the names against the registry after one read of it
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class WasteRecipientRules {

    //the household is four people today; a list longer than this is no list of members
    static final int MAX_RECIPIENTS = 20;

    static void checkNames(final List<String> names) {
        if (names.size() > MAX_RECIPIENTS) {
            throw new InvalidWasteRecipientsException(
                "At most " + MAX_RECIPIENTS + " recipients, the list has " + names.size());
        }
        if (names.stream().anyMatch(name -> name == null || name.isBlank())) {
            throw new InvalidWasteRecipientsException("A recipient has no name");
        }
    }

    //every name names a member switched on, and no member is named twice - whatever the case of the names
    static void checkMembers(final List<NamedMember> members) {
        final Set<String> seen = new HashSet<>();
        for (final NamedMember member : members) {
            if (member.name() == null) {
                throw new InvalidWasteRecipientsException("No household member named [" + member.requested() + "]");
            }
            if (!member.active()) {
                throw new InvalidWasteRecipientsException("[" + member.name() + "] is switched off");
            }
            if (!seen.add(member.name())) {
                throw new InvalidWasteRecipientsException("[" + member.name() + "] is listed twice");
            }
        }
    }
}
