-- Weight given by the extraction. Until this migration it was stored only in Neo4j.
-- NULL means unknown: triples created before this migration. The graph rebuild keeps the weight the graph has for them.
ALTER TABLE triples
    ADD COLUMN weight DOUBLE PRECISION;
