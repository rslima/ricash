package com.rslima.ricash.ledgers.accounts;

import com.rslima.ricash.ledgers.CopyFromLedgerRequest;
import com.rslima.ricash.web.AuthenticatedUser;
import com.rslima.ricash.web.PagedModels;
import com.rslima.ricash.web.Pages;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.hateoas.CollectionModel;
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

import org.springframework.http.MediaType;

import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

@RestController
@RequestMapping(value = "/v1/ledgers/{ledgerSlug}/accounts", produces = JSON_API_VALUE)
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;
    private final AccountMapper accountMapper;
    private final AuthenticatedUser authenticatedUser;
    private final Pages pages;
    private final PagedModels pagedModels;

    @GetMapping
    public PagedModel<EntityModel<AccountResource>> listAccounts(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal,
            @RequestParam(name = "page[number]", required = false, defaultValue = "0") int page,
            @RequestParam(name = "page[size]", required = false, defaultValue = "20") int size) {

        final var pageable = pages.of(page, size);
        var accountResources = accountService.listLedgerAccounts(authenticatedUser.userId(principal), ledgerSlug, pageable)
                .map(account -> toEntityModel(ledgerSlug, account, principal));

        return pagedModels.toPagedModel(accountResources,
                p -> methodOn(AccountController.class).listAccounts(ledgerSlug, principal, p, pageable.getPageSize()));
    }

    @GetMapping("/{accountId}")
    public EntityModel<AccountResource> getAccount(
            @PathVariable String ledgerSlug,
            @PathVariable String accountId,
            JwtAuthenticationToken principal) {

        final var account = accountService.find(authenticatedUser.userId(principal), ledgerSlug, accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));

        return toEntityModel(ledgerSlug, account, principal);
    }

    @PostMapping
    public ResponseEntity<EntityModel<AccountResource>> createAccount(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal,
            @Valid @RequestBody CreateAccountRequest request) {

        Account createdAccount = accountService.create(authenticatedUser.userId(principal), ledgerSlug, request);
        EntityModel<AccountResource> entityModel = toEntityModel(ledgerSlug, createdAccount, principal);

        return ResponseEntity
                .created(linkTo(methodOn(AccountController.class).getAccount(ledgerSlug, createdAccount.id(), principal)).toUri())
                .body(entityModel);
    }

    @PutMapping("/{accountId}")
    public EntityModel<AccountResource> updateAccount(
            @PathVariable String ledgerSlug,
            @PathVariable String accountId,
            JwtAuthenticationToken principal,
            @Valid @RequestBody UpdateAccountRequest request) {

        Account updatedAccount = accountService.update(authenticatedUser.userId(principal), ledgerSlug, accountId, request);
        return toEntityModel(ledgerSlug, updatedAccount, principal);
    }

    /**
     * Copies another of the caller's ledgers' account tree into this ledger
     * (no transactions); answers with the accounts it created.
     */
    @PostMapping("/copy")
    public CollectionModel<EntityModel<AccountResource>> copyAccounts(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal,
            @Valid @RequestBody CopyFromLedgerRequest request) {

        var copied = accountService.copyAccounts(authenticatedUser.userId(principal), ledgerSlug,
                request.sourceLedgerSlug());
        return CollectionModel.of(copied.stream()
                .map(account -> toEntityModel(ledgerSlug, account, principal))
                .toList());
    }

    @GetMapping(value = "/balance-summary", produces = { MediaType.APPLICATION_JSON_VALUE, JSON_API_VALUE })
    public ResponseEntity<BalanceSummaryResource> getBalanceSummary(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal) {

        var summary = accountService.getBalanceSummary(authenticatedUser.userId(principal), ledgerSlug);
        var resource = new BalanceSummaryResource(ledgerSlug, summary.balanceByCurrency());
        return ResponseEntity.ok(resource);
    }

    @DeleteMapping("/{accountId}")
    public ResponseEntity<Void> deleteAccount(
            @PathVariable String ledgerSlug,
            @PathVariable String accountId,
            JwtAuthenticationToken principal) {

        accountService.delete(authenticatedUser.userId(principal), ledgerSlug, accountId);
        return ResponseEntity.noContent().build();
    }

    private EntityModel<AccountResource> toEntityModel(String ledgerSlug, Account account, JwtAuthenticationToken principal) {
        AccountResource resource = accountMapper.toResource(account);
        EntityModel<AccountResource> entityModel = EntityModel.of(resource);
        entityModel.add(linkTo(methodOn(AccountController.class).getAccount(ledgerSlug, account.id(), principal)).withSelfRel());
        return entityModel;
    }

}
