package com.rslima.ricash.ledgers.instruments;

import com.rslima.ricash.sql.SqlFiles;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

@RequiredArgsConstructor
public class PortfolioJdbcRepository implements PortfolioRepository {
    private final JdbcClient jdbcClient;
    private final SqlFiles sqlFiles;

    @Override
    public List<PositionData> aggregatePositions(String ledgerId) {
        return jdbcClient.sql(sqlFiles.load("portfolio/aggregate-positions.sql"))
                .param("ledgerId", ledgerId)
                .query(PositionData.class)
                .list();
    }

    @Override
    public List<PositionData> aggregatePositions(String ledgerId, String accountId) {
        return jdbcClient.sql(sqlFiles.load("portfolio/aggregate-account-positions.sql"))
                .param("ledgerId", ledgerId)
                .param("accountId", accountId)
                .query(PositionData.class)
                .list();
    }
}
