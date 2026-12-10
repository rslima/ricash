package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.web.AuthenticatedUser;
import com.rslima.ricash.web.PagedModels;
import com.rslima.ricash.web.Pages;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.toedter.spring.hateoas.jsonapi.MediaTypes.JSON_API_VALUE;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

@RestController
@RequestMapping(value = "/v1/ledgers/{ledgerSlug}/instrument-prices", produces = JSON_API_VALUE)
@RequiredArgsConstructor
@Slf4j
public class InstrumentPriceController {

    private final InstrumentPriceService instrumentPriceService;
    private final InstrumentService instrumentService;
    private final InstrumentPriceMapper instrumentPriceMapper;
    private final AuthenticatedUser authenticatedUser;
    private final Pages pages;
    private final PagedModels pagedModels;

    @GetMapping
    public PagedModel<EntityModel<InstrumentPriceResource>> listPrices(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal,
            @RequestParam(name = "page[number]", required = false, defaultValue = "0") int page,
            @RequestParam(name = "page[size]", required = false, defaultValue = "50") int size,
            @RequestParam(name = "instrumentId", required = false) String instrumentId) {

        final var userId = authenticatedUser.userId(principal);
        final var pageable = pages.of(page, size);

        // Load instruments for symbol lookup
        Map<String, Instrument> instrumentMap = instrumentService.listAllByLedger(userId, ledgerSlug).stream()
                .collect(Collectors.toMap(Instrument::id, Function.identity()));

        Page<EntityModel<InstrumentPriceResource>> priceResources;

        if (instrumentId != null && !instrumentId.isBlank()) {
            priceResources = instrumentPriceService.listByInstrument(userId, ledgerSlug, instrumentId, pageable)
                    .map(price -> toEntityModel(price, instrumentMap.get(price.instrumentId()), ledgerSlug, principal));
        } else {
            priceResources = instrumentPriceService.listByLedger(userId, ledgerSlug, pageable)
                    .map(price -> toEntityModel(price, instrumentMap.get(price.instrumentId()), ledgerSlug, principal));
        }

        return pagedModels.toPagedModel(priceResources,
                p -> methodOn(InstrumentPriceController.class).listPrices(ledgerSlug, principal, p, pageable.getPageSize(), instrumentId));
    }

    /**
     * One instrument's prices in date order from {@code since} on (all of them
     * when absent), for the price chart. Not paginated: a single series,
     * bounded by the requested range.
     */
    @GetMapping("/history")
    public CollectionModel<EntityModel<InstrumentPriceResource>> priceHistory(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal,
            @RequestParam(name = "instrumentId") String instrumentId,
            @RequestParam(name = "since", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate since) {

        final var userId = authenticatedUser.userId(principal);
        final var prices = instrumentPriceService.history(userId, ledgerSlug, instrumentId, since);
        // history() already rejected an instrument outside the caller's ledger.
        final var instrument = instrumentService.find(userId, ledgerSlug, instrumentId).orElse(null);
        return CollectionModel.of(prices.stream()
                .map(price -> toEntityModel(price, instrument, ledgerSlug, principal))
                .toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EntityModel<InstrumentPriceResource> createPrice(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal,
            @Valid @RequestBody CreateInstrumentPriceRequest request) {

        final var userId = authenticatedUser.userId(principal);

        Instrument instrument = instrumentService.find(userId, ledgerSlug, request.instrumentId())
                .orElseThrow(() -> new InstrumentNotFoundException(request.instrumentId()));

        InstrumentPrice created = instrumentPriceService.savePrice(
                userId,
                ledgerSlug,
                request.instrumentId(),
                request.price(),
                request.effectiveDate(),
                "MANUAL"
        );

        return toEntityModel(created, instrument, ledgerSlug, principal);
    }

    /** Admin only (a URL rule in SecurityConfiguration): it spends provider quota. */
    @PostMapping("/fetch")
    @ResponseStatus(HttpStatus.CREATED)
    public EntityModel<InstrumentPriceResource> fetchPrices(
            @PathVariable String ledgerSlug,
            JwtAuthenticationToken principal,
            @Valid @RequestBody FetchInstrumentPricesRequest request) {

        final var userId = authenticatedUser.userId(principal);

        Instrument instrument = instrumentService.find(userId, ledgerSlug, request.instrumentId())
                .orElseThrow(() -> new InstrumentNotFoundException(request.instrumentId()));

        log.info("Fetching external prices for instrument {} (ISIN {}) from {}",
                instrument.symbol(), instrument.isin(), request.from());

        InstrumentPrice latest = instrumentPriceService.fetchPrices(
                userId, ledgerSlug, request.instrumentId(), request.from());

        return toEntityModel(latest, instrument, ledgerSlug, principal);
    }

    @DeleteMapping("/{priceId}")
    public ResponseEntity<Void> deletePrice(
            @PathVariable String ledgerSlug,
            @PathVariable String priceId,
            JwtAuthenticationToken principal) {

        instrumentPriceService.delete(authenticatedUser.userId(principal), ledgerSlug, priceId);
        return ResponseEntity.noContent().build();
    }

    private EntityModel<InstrumentPriceResource> toEntityModel(InstrumentPrice price, Instrument instrument, String ledgerSlug, JwtAuthenticationToken principal) {
        InstrumentPriceResource resource = instrumentPriceMapper.toResource(price, instrument);
        return EntityModel.of(resource);
    }
}
