package com.rslima.ricash.ledgers.accounts;

/**
 * An account's own fields without the balance rollup ({@code sql/accounts/list-account-nodes.sql}):
 * what copying an account tree between ledgers reads from both sides.
 */
public record AccountNode(String id, String parentAccountId, String slug, String name, String description,
                          String currency, AccountType type, AccountStatus status) {
}
