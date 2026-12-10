package com.rslima.ricash.ledgers.exchangerates;

import com.github.f4b6a3.uuid.UuidCreator;
import com.rslima.ricash.web.AuthenticatedUser;
import com.rslima.ricash.web.PagedModels;
import com.rslima.ricash.web.Pages;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

@RestController
@RequestMapping(value = "/v1/exchange-rates", produces = JSON_API_VALUE)
@RequiredArgsConstructor
@Slf4j
public class ExchangeRateController {

    private final ExchangeRateMapper exchangeRateMapper;
    private final ExchangeRateService exchangeRateService;
    private final AuthenticatedUser authenticatedUser;
    private final Pages pages;
    private final PagedModels pagedModels;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EntityModel<ExchangeRateResource> createExchangeRate(
            JwtAuthenticationToken principal,
            @Valid @RequestBody CreateExchangeRateRequest request) {

        var saved = exchangeRateService.saveManualRate(authenticatedUser.userId(principal),
                request.fromCurrency(), request.toCurrency(), request.rate(), request.effectiveDate());
        return toEntityModel(exchangeRateMapper.toResource(saved));
    }

    /** Admin only (a URL rule in SecurityConfiguration): it spends provider quota. */
    @PostMapping("/fetch")
    @ResponseStatus(HttpStatus.CREATED)
    public EntityModel<ExchangeRateResource> fetchExchangeRate(
            JwtAuthenticationToken principal,
            @Valid @RequestBody FetchExchangeRateRequest request) {

        log.info("Fetching exchange rate from external provider: {} -> {} on {}",
                request.fromCurrency(), request.toCurrency(), request.date());

        var saved = exchangeRateService
                .refreshRate(request.fromCurrency(), request.toCurrency(), request.date())
                .orElseThrow(() -> new ExchangeRateNotAvailableException(
                        request.fromCurrency(), request.toCurrency(), request.date()));

        return toEntityModel(exchangeRateMapper.toResource(saved));
    }

    /**
     * Re-fetches every stored provider rate from the external provider and
     * reports how many changed. MANUAL rates are never touched. Admin only
     * (a URL rule in SecurityConfiguration).
     */
    @PostMapping("/refetch")
    public EntityModel<ExchangeRateRefetchResource> refetchStoredRates(JwtAuthenticationToken principal) {
        var result = exchangeRateService.refetchStoredRates();
        return EntityModel.of(new ExchangeRateRefetchResource(
                UuidCreator.getTimeOrderedEpoch().toString(),
                result.pairs(), result.changed(), result.unchanged(), result.unavailable()));
    }

    /** Every directed pair with at least one rate the caller sees, for the chart's pair picker. */
    @GetMapping("/pairs")
    public CollectionModel<EntityModel<CurrencyPairResource>> listPairs(JwtAuthenticationToken principal) {
        return CollectionModel.of(exchangeRateService.listPairs(authenticatedUser.userId(principal)).stream()
                .map(CurrencyPairResource::of)
                .map(EntityModel::of)
                .toList());
    }

    /**
     * One pair's rates in date order from {@code since} on (all of them when
     * absent), for the exchange-rate chart. Not paginated: a single series,
     * bounded by the requested range.
     */
    @GetMapping("/history")
    public CollectionModel<EntityModel<ExchangeRateResource>> history(
            JwtAuthenticationToken principal,
            @RequestParam(name = "fromCurrency") String fromCurrency,
            @RequestParam(name = "toCurrency") String toCurrency,
            @RequestParam(name = "since", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate since) {
        return CollectionModel.of(exchangeRateService.history(authenticatedUser.userId(principal), fromCurrency, toCurrency, since).stream()
                .map(exchangeRateMapper::toResource)
                .map(this::toEntityModel)
                .toList());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteExchangeRate(
            JwtAuthenticationToken principal,
            @PathVariable String id) {
        exchangeRateService.deleteRate(authenticatedUser.userId(principal), authenticatedUser.isAdmin(principal), id);
    }

    @GetMapping
    public PagedModel<EntityModel<ExchangeRateResource>> listExchangeRates(
            JwtAuthenticationToken principal,
            @RequestParam(name = "page[number]", required = false, defaultValue = "0") int page,
            @RequestParam(name = "page[size]", required = false, defaultValue = "20") int size) {

        final var pageable = pages.of(page, size);
        var exchangeRates = exchangeRateService.listRates(authenticatedUser.userId(principal), pageable)
                .map(exchangeRateMapper::toResource)
                .map(this::toEntityModel);

        return pagedModels.toPagedModel(exchangeRates,
                p -> methodOn(ExchangeRateController.class).listExchangeRates(principal, p, pageable.getPageSize()));
    }

    private EntityModel<ExchangeRateResource> toEntityModel(ExchangeRateResource resource) {
        return EntityModel.of(resource);
    }
}
