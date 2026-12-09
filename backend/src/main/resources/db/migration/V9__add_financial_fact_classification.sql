ALTER TABLE extracted_facts
    ADD COLUMN category VARCHAR(32);
ALTER TABLE extracted_facts ADD COLUMN fact_type VARCHAR(24);

UPDATE extracted_facts
SET category = 'OTHER',
    fact_type = 'REPORTED';

ALTER TABLE extracted_facts
    ALTER COLUMN category SET NOT NULL;
ALTER TABLE extracted_facts
    ALTER COLUMN fact_type SET NOT NULL;

ALTER TABLE extracted_facts
    ADD CONSTRAINT ck_extracted_facts_category
        CHECK (category IN (
            'COMPANY_INFORMATION',
            'FINANCIAL_PERFORMANCE',
            'BALANCE_SHEET',
            'CASH_FLOW',
            'OPERATIONS',
            'COSTS',
            'MANAGEMENT_COMMENTARY',
            'OTHER'
        ));
ALTER TABLE extracted_facts
    ADD CONSTRAINT ck_extracted_facts_fact_type
        CHECK (fact_type IN ('REPORTED', 'CALCULATED', 'MANAGEMENT_STATED'));
