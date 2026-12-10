package com.rslima.ricash.ledgers.envelopes;

import com.rslima.ricash.ledgers.DateRanges;
import com.rslima.ricash.web.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping(value = "/v1/ledgers/{ledgerSlug}")
@RequiredArgsConstructor
public class BudgetController {

    private final EnvelopeService envelopeService;
    private final EnvelopeMapper envelopeMapper;
    private final AuthenticatedUser authenticatedUser;
    private final DateRanges dateRanges;

    @GetMapping(value = "/budget", produces = { MediaType.APPLICATION_JSON_VALUE, "application/vnd.api+json" })
    public ResponseEntity<BudgetSummaryResource> getBudgetSummary(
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

        return ResponseEntity.ok(resource);
    }

    @GetMapping(value = "/envelope-mappings", produces = { MediaType.APPLICATION_JSON_VALUE, "application/vnd.api+json" })
    public ResponseEntity<Map<String, String>> getAllEnvelopeMappings(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal) {

        Map<String, String> mappings = envelopeService.getAllEnvelopeMappings(authenticatedUser.userId(principal), ledgerSlug);
        return ResponseEntity.ok(mappings);
    }
}
