CREATE OR REPLACE FUNCTION app.reject_immutable_event_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'immutable event data cannot be updated or deleted: %.%', TG_TABLE_SCHEMA, TG_TABLE_NAME
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER lot_events_immutable
    BEFORE UPDATE OR DELETE ON app.lot_events
    FOR EACH ROW EXECUTE FUNCTION app.reject_immutable_event_mutation();

CREATE TRIGGER event_lot_links_immutable
    BEFORE UPDATE OR DELETE ON app.event_lot_links
    FOR EACH ROW EXECUTE FUNCTION app.reject_immutable_event_mutation();

CREATE TRIGGER lot_edges_immutable
    BEFORE UPDATE OR DELETE ON app.lot_edges
    FOR EACH ROW EXECUTE FUNCTION app.reject_immutable_event_mutation();

CREATE TRIGGER lot_event_chain_immutable
    BEFORE UPDATE OR DELETE ON app.lot_event_chain
    FOR EACH ROW EXECUTE FUNCTION app.reject_immutable_event_mutation();
