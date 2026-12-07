package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

@RequiredArgsConstructor
@Slf4j
public class PortfolioJdbcRepository implements PortfolioRepository {
    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;

    @Override
    public List<PositionData> aggregatePositions(String ledgerId) {
        log.debug("Aggregating all positions for ledger {}", ledgerId);

        return jdbcClient.sql(sqlFiles.load("portfolio/aggregate-positions.sql"))
                .param("ledgerId", ledgerId)
                .query(PositionData.class)
                .list();
    }

    @Override
    public List<PositionData> aggregatePositions(String ledgerId, String accountId) {
        log.debug("Aggregating positions for account {} in ledger {}", accountId, ledgerId);

        return jdbcClient.sql(sqlFiles.load("portfolio/aggregate-account-positions.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .query(PositionData.class)
                .list();
    }
}
