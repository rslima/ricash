package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.ledgers.DateRanges;
import com.rslima.ricash.web.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.EntityModel;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;

@RestController
@RequestMapping(value = "/v1/ledgers/{ledgerSlug}", produces = JSON_API_VALUE)
@RequiredArgsConstructor
public class BudgetController {

    private final EnvelopeService envelopeService;
    private final EnvelopeMapper envelopeMapper;
    private final AuthenticatedUser authenticatedUser;
    private final DateRanges dateRanges;

    @GetMapping("/budget")
    public EntityModel<BudgetSummaryResource> getBudgetSummary(
            @PathVariable String ledgerSlug,
            @RequestParam int year,
            @RequestParam int month,
            JwtAuthenticationToken principal) {

        var balances = envelopeService.getBudgetSummary(authenticatedUser.userId(principal), ledgerSlug, year, month);
        var toBeBudgeted = envelopeService.getToBeBudgeted(authenticatedUser.userId(principal), ledgerSlug, year, month);

        var resource = new BudgetSummaryResource(
                dateRanges.periodId(year, month),
                year,
                month,
                toBeBudgeted.firstEntry().getValue(),
                toBeBudgeted,
                envelopeMapper.toEnvelopeBalanceResources(balances)
        );

        return EntityModel.of(resource);
    }

    @GetMapping("/envelope-mappings")
    public EntityModel<EnvelopeMappingsResource> getAllEnvelopeMappings(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal) {

        return EntityModel.of(new EnvelopeMappingsResource(ledgerSlug,
                envelopeService.getAllEnvelopeMappings(authenticatedUser.userId(principal), ledgerSlug)));
    }
}
