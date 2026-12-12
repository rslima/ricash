package com.rslima.ricash.ledgers;

import com.rslima.ricash.ledgers.accounts.AccountJdbcRepository;
import com.rslima.ricash.ledgers.accounts.AccountRepository;
import com.rslima.ricash.ledgers.accounts.AccountService;
import com.rslima.ricash.ledgers.accounts.AccountServiceBean;
import com.rslima.ricash.ledgers.envelopes.EnvelopeAccountMappingJdbcRepository;
import com.rslima.ricash.ledgers.envelopes.EnvelopeAccountMappingRepository;
import com.rslima.ricash.ledgers.envelopes.EnvelopeAllocationJdbcRepository;
import com.rslima.ricash.ledgers.envelopes.EnvelopeAllocationRepository;
import com.rslima.ricash.ledgers.envelopes.EnvelopeJdbcRepository;
import com.rslima.ricash.ledgers.envelopes.EnvelopeRepository;
import com.rslima.ricash.ledgers.envelopes.EnvelopeService;
import com.rslima.ricash.ledgers.envelopes.EnvelopeServiceBean;
import com.rslima.ricash.ledgers.exchangerates.ExchangeRateJdbcRepository;
import com.rslima.ricash.ledgers.exchangerates.ExchangeRateRepository;
import com.rslima.ricash.ledgers.exchangerates.ExchangeRateService;
import com.rslima.ricash.ledgers.exchangerates.ExchangeRateServiceBean;
import com.rslima.ricash.ledgers.exchangerates.ExternalExchangeRateService;
import com.rslima.ricash.ledgers.exchangerates.ProviderLookupBudget;
import com.rslima.ricash.ledgers.instruments.InstrumentJdbcRepository;
import com.rslima.ricash.ledgers.instruments.InstrumentPriceJdbcRepository;
import com.rslima.ricash.ledgers.instruments.InstrumentPriceRepository;
import com.rslima.ricash.ledgers.instruments.InstrumentPriceService;
import com.rslima.ricash.ledgers.instruments.InstrumentPriceServiceBean;
import com.rslima.ricash.ledgers.instruments.InstrumentRepository;
import com.rslima.ricash.ledgers.instruments.InstrumentService;
import com.rslima.ricash.ledgers.instruments.InstrumentServiceBean;
import com.rslima.ricash.ledgers.instruments.PortfolioJdbcRepository;
import com.rslima.ricash.ledgers.instruments.PortfolioRepository;
import com.rslima.ricash.ledgers.instruments.PortfolioService;
import com.rslima.ricash.ledgers.instruments.PortfolioServiceBean;
import com.rslima.ricash.ledgers.instruments.EodhdPriceService;
import com.rslima.ricash.ledgers.transactions.TransactionJdbcRepository;
import com.rslima.ricash.ledgers.transactions.TransactionRepository;
import com.rslima.ricash.ledgers.transactions.TransactionService;
import com.rslima.ricash.ledgers.transactions.TransactionServiceBean;
import com.rslima.ricash.ledgers.transactions.export.CsvTransactionExporter;
import com.rslima.ricash.ledgers.transactions.export.OfxTransactionExporter;
import com.rslima.ricash.ledgers.transactions.export.TransactionExportService;
import com.rslima.ricash.ledgers.transactions.export.TransactionExportServiceBean;
import com.rslima.ricash.users.UserRepository;
import com.rslima.ricash.configuration.ExchangeRateProviderProperties;
import com.rslima.ricash.configuration.InstrumentPriceProviderProperties;
import com.rslima.ricash.sql.SqlFiles;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class LedgerConfiguration {

    /**
     * The application clock. Services take it instead of calling
     * Instant.now()/LocalDate.now() so tests can pin time. Exchange rates use
     * their own Sao Paulo clock (see exchangeRateService).
     */
    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    public SlugService slugService() {
        return new SlugService();
    }

    @Bean
    public TreeMerge treeMerge() {
        return new TreeMerge();
    }

    @Bean
    public DateRanges dateRanges() {
        return new DateRanges();
    }

    @Bean
    public LedgerAccess ledgerAccess(LedgerRepository ledgerRepository) {
        return new LedgerAccess(ledgerRepository);
    }

    @Bean
    public ProviderItemCounter providerItemCounter(MeterRegistry meterRegistry) {
        return new ProviderItemCounter(meterRegistry);
    }

    @Bean
    public ExternalExchangeRateService externalExchangeRateService(
            RestClient.Builder restClientBuilder,
            ExchangeRateProviderProperties exchangeRateProviderProperties
    ) {
        // Timeouts come from the auto-configured builder (spring.http.clients.*).
        return new ExternalExchangeRateService(restClientBuilder.build(), exchangeRateProviderProperties);
    }

    // Instrument beans
    @Bean
    public InstrumentService instrumentService(InstrumentRepository instrumentRepository,
                                               InstrumentPriceRepository instrumentPriceRepository,
                                               LedgerAccess ledgerAccess,
                                               InstrumentPriceProviderProperties instrumentPriceProviderProperties,
                                               Clock clock) {
        return new InstrumentServiceBean(instrumentRepository, instrumentPriceRepository, ledgerAccess,
                instrumentPriceProviderProperties, clock);
    }

    @Bean
    public InstrumentRepository instrumentRepository(JdbcClient jdbcClient, SqlFiles sqlFiles) {
        return new InstrumentJdbcRepository(jdbcClient, sqlFiles);
    }

    @Bean
    public EodhdPriceService eodhdPriceService(
            RestClient.Builder restClientBuilder,
            InstrumentPriceProviderProperties instrumentPriceProviderProperties,
            Clock clock
    ) {
        // Timeouts come from the auto-configured builder (spring.http.clients.*).
        return new EodhdPriceService(restClientBuilder.build(), instrumentPriceProviderProperties, clock);
    }

    @Bean
    public InstrumentPriceService instrumentPriceService(
            InstrumentPriceRepository instrumentPriceRepository,
            InstrumentRepository instrumentRepository,
            LedgerAccess ledgerAccess,
            EodhdPriceService eodhdPriceService,
            InstrumentPriceProviderProperties instrumentPriceProviderProperties,
            Clock clock,
            ProviderItemCounter providerItemCounter
    ) {
        return new InstrumentPriceServiceBean(instrumentPriceRepository, instrumentRepository, ledgerAccess,
                eodhdPriceService, instrumentPriceProviderProperties, clock, providerItemCounter);
    }

    @Bean
    public InstrumentPriceRepository instrumentPriceRepository(JdbcClient jdbcClient, SqlFiles sqlFiles) {
        return new InstrumentPriceJdbcRepository(jdbcClient, sqlFiles);
    }

    @Bean
    public PortfolioRepository portfolioRepository(JdbcClient jdbcClient, SqlFiles sqlFiles) {
        return new PortfolioJdbcRepository(jdbcClient, sqlFiles);
    }

    @Bean
    public PortfolioService portfolioService(
            PortfolioRepository portfolioRepository,
            InstrumentRepository instrumentRepository,
            InstrumentPriceRepository instrumentPriceRepository,
            LedgerAccess ledgerAccess
    ) {
        return new PortfolioServiceBean(portfolioRepository, instrumentRepository, instrumentPriceRepository, ledgerAccess);
    }

    @Bean
    public LedgerService ledgerService(LedgerRepository ledgerRepository, SlugService slugService,
                                       UserRepository userRepository, AccountService accountService,
                                       EnvelopeService envelopeService, InstrumentService instrumentService,
                                       LedgerAccess ledgerAccess, Clock clock) {
        return new LedgerServiceBean(ledgerRepository, slugService, userRepository, accountService,
                envelopeService, instrumentService, ledgerAccess, clock);
    }

    @Bean
    public LedgerRepository ledgerRepository(JdbcClient jdbcClient, SqlFiles sqlFiles) {
        return new LedgerJdbcRepository(jdbcClient, sqlFiles);
    }

    @Bean
    public AccountService accountService(AccountRepository accountRepository, LedgerAccess ledgerAccess,
                                         SlugService slugService, TreeMerge treeMerge, Clock clock) {
        return new AccountServiceBean(accountRepository, ledgerAccess, slugService, treeMerge, clock);
    }

    @Bean
    public AccountRepository accountRepository(JdbcClient jdbcClient, SqlFiles sqlFiles) {
        return new AccountJdbcRepository(jdbcClient, sqlFiles);
    }

    @Bean
    public TransactionService transactionService(
            TransactionRepository transactionRepository,
            LedgerAccess ledgerAccess,
            AccountRepository accountRepository,
            ExchangeRateService exchangeRateService,
            EnvelopeRepository envelopeRepository,
            InstrumentRepository instrumentRepository,
            Clock clock
    ) {
        return new TransactionServiceBean(transactionRepository, ledgerAccess, accountRepository, exchangeRateService,
                envelopeRepository, instrumentRepository, clock);
    }

    @Bean
    public TransactionRepository transactionRepository(JdbcClient jdbcClient, SqlFiles sqlFiles,
                                                       DateRanges dateRanges) {
        return new TransactionJdbcRepository(jdbcClient, sqlFiles, dateRanges);
    }

    @Bean
    public CsvTransactionExporter csvTransactionExporter() {
        return new CsvTransactionExporter();
    }

    @Bean
    public OfxTransactionExporter ofxTransactionExporter() {
        return new OfxTransactionExporter();
    }

    @Bean
    public TransactionExportService transactionExportService(
            TransactionRepository transactionRepository,
            LedgerAccess ledgerAccess,
            CsvTransactionExporter csvTransactionExporter,
            OfxTransactionExporter ofxTransactionExporter,
            Clock clock
    ) {
        return new TransactionExportServiceBean(transactionRepository, ledgerAccess, csvTransactionExporter,
                ofxTransactionExporter, clock);
    }

    @Bean
    public ExchangeRateService exchangeRateService(
            ExchangeRateRepository exchangeRateRepository,
            UserRepository userRepository,
            ExternalExchangeRateService externalExchangeRateService,
            ProviderItemCounter providerItemCounter,
            ProviderLookupBudget providerLookupBudget
    ) {
        // The rate sweep stamps rows with "today" in the zone its cron fires
        // in (see ExchangeRateRefreshScheduler) so rates land on the right
        // calendar date whatever the server timezone is.
        return new ExchangeRateServiceBean(exchangeRateRepository, userRepository, externalExchangeRateService,
                Clock.system(ZoneId.of("America/Sao_Paulo")), providerItemCounter, providerLookupBudget);
    }

    @Bean
    public ProviderLookupBudget providerLookupBudget(ExchangeRateProviderProperties properties) {
        // Days in the exchange rates' own zone, like the rest of that domain.
        return new ProviderLookupBudget(Clock.system(ZoneId.of("America/Sao_Paulo")),
                properties.userLookupsPerDay(), properties.lookupsPerDay());
    }

    @Bean
    public ExchangeRateRepository exchangeRateRepository(JdbcClient jdbcClient, SqlFiles sqlFiles) {
        return new ExchangeRateJdbcRepository(jdbcClient, sqlFiles);
    }

    // Envelope beans
    @Bean
    public EnvelopeService envelopeService(
            EnvelopeRepository envelopeRepository,
            EnvelopeAllocationRepository allocationRepository,
            EnvelopeAccountMappingRepository mappingRepository,
            LedgerAccess ledgerAccess,
            AccountRepository accountRepository,
            TreeMerge treeMerge,
            Clock clock
    ) {
        return new EnvelopeServiceBean(envelopeRepository, allocationRepository, mappingRepository, ledgerAccess,
                accountRepository, treeMerge, clock);
    }

    @Bean
    public EnvelopeRepository envelopeRepository(JdbcClient jdbcClient, SqlFiles sqlFiles) {
        return new EnvelopeJdbcRepository(jdbcClient, sqlFiles);
    }

    @Bean
    public EnvelopeAllocationRepository envelopeAllocationRepository(JdbcClient jdbcClient, SqlFiles sqlFiles,
                                                                     DateRanges dateRanges) {
        return new EnvelopeAllocationJdbcRepository(jdbcClient, sqlFiles, dateRanges);
    }

    @Bean
    public EnvelopeAccountMappingRepository envelopeAccountMappingRepository(JdbcClient jdbcClient, SqlFiles sqlFiles) {
        return new EnvelopeAccountMappingJdbcRepository(jdbcClient, sqlFiles);
    }
}
