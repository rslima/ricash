package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

@RequiredArgsConstructor
@Slf4j
public class PortfolioJdbcRepository implements PortfolioRepository {
    private static final String AGGREGATE_POSITIONS = SqlFiles.load("portfolio/aggregate-positions.sql");
    private static final String AGGREGATE_ACCOUNT_POSITIONS = SqlFiles.load("portfolio/aggregate-account-positions.sql");

    private final JdbcClient jdbcClient;

    @Override
    public List<PositionData> aggregatePositions(String ledgerId) {
        log.debug("Aggregating all positions for ledger {}", ledgerId);

        return jdbcClient.sql(AGGREGATE_POSITIONS)
                .param("ledgerId", ledgerId)
                .query(PositionData.class)
                .list();
    }

    @Override
    public List<PositionData> aggregatePositions(String ledgerId, String accountId) {
        log.debug("Aggregating positions for account {} in ledger {}", accountId, ledgerId);

        return jdbcClient.sql(AGGREGATE_ACCOUNT_POSITIONS)
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .query(PositionData.class)
                .list();
    }
}
