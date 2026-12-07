UPDATE envelopes SET name = :name, description = :description, type = :type, currency = :currency, status = :status, parent_envelope_id = :parentEnvelopeId
WHERE ledger_id = :ledgerId AND id = :envelopeId
