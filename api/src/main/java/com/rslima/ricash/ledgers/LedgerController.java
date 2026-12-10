package com.rslima.ricash.ledgers;


import com.rslima.ricash.web.AuthenticatedUser;
import com.rslima.ricash.web.PagedModels;
import com.rslima.ricash.web.Pages;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

@RestController
@RequestMapping(value = "/v1/ledgers", produces = JSON_API_VALUE)
@RequiredArgsConstructor
public class LedgerController {

    private final LedgerService ledgerService;
    private final LedgerMapper ledgerMapper;
    private final AuthenticatedUser authenticatedUser;
    private final Pages pages;
    private final PagedModels pagedModels;

    @GetMapping
    public PagedModel<EntityModel<LedgerResource>> listLedgers(
            JwtAuthenticationToken principal,
            @RequestParam(name = "page[number]", required = false, defaultValue = "0") int page,
            @RequestParam(name = "page[size]", required = false, defaultValue = "20") int size) {

        final var pageable = pages.of(page, size);
        var ledgerResources = ledgerService.listUserLedgers(authenticatedUser.userId(principal), pageable)
                .map(ledger -> toEntityModel(ledger, principal));

        return pagedModels.toPagedModel(ledgerResources,
                p -> methodOn(LedgerController.class).listLedgers(principal, p, pageable.getPageSize()));
    }

    @GetMapping("/{slug}")
    public EntityModel<LedgerResource> getLedger(@PathVariable final String slug,
                                                  JwtAuthenticationToken principal) {
        final var ledger = ledgerService.findBySlug(authenticatedUser.userId(principal), slug)
                .orElseThrow(() -> new LedgerNotFoundException(slug));

        return toEntityModel(ledger, principal);
    }

    @PostMapping
    public ResponseEntity<EntityModel<LedgerResource>> createLedger(
            JwtAuthenticationToken principal,
            @Valid @RequestBody CreateLedgerRequest request) {

        Ledger createdLedger = ledgerService.create(authenticatedUser.userId(principal), request);
        EntityModel<LedgerResource> entityModel = toEntityModel(createdLedger, principal);

        return ResponseEntity
                .created(linkTo(methodOn(LedgerController.class).getLedger(createdLedger.slug(), principal)).toUri())
                .body(entityModel);
    }

    @PutMapping("/{slug}")
    public EntityModel<LedgerResource> updateLedger(
            @PathVariable String slug,
            JwtAuthenticationToken principal,
            @Valid @RequestBody UpdateLedgerRequest request) {

        Ledger updatedLedger = ledgerService.update(authenticatedUser.userId(principal), slug, request);
        return toEntityModel(updatedLedger, principal);
    }

    @DeleteMapping("/{slug}")
    public ResponseEntity<Void> deleteLedger(@PathVariable String slug, JwtAuthenticationToken principal) {
        ledgerService.delete(authenticatedUser.userId(principal), slug);
        return ResponseEntity.noContent().build();
    }

    private EntityModel<LedgerResource> toEntityModel(Ledger ledger, JwtAuthenticationToken principal) {
        LedgerResource resource = ledgerMapper.toResource(ledger);
        EntityModel<LedgerResource> entityModel = EntityModel.of(resource);
        entityModel.add(linkTo(methodOn(LedgerController.class).getLedger(ledger.slug(), principal)).withSelfRel());
        return entityModel;
    }

}
