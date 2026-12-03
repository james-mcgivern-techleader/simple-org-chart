-- Minimal baseline for component tests that deliberately bypass the setup wizard.
-- Replay/parity tests must complete real setup instead of relying on this fixture.
TRUNCATE organisation_history_range_receipt_item, organisation_history_range_receipt,
    organisation_history_cursor, organisation_history_checkpoint_fragment, organisation_history_checkpoint, organisation_change_event,
    organisation_change_set, organisation_history_blob;
UPDATE application_setup SET owner_user_id='00000000-0000-0000-0000-000000001001', step='COMPLETE',
    job_role_id='00000000-0000-0000-0000-000000001002', team_id=NULL, organisation_revision=0 WHERE id=1;
INSERT INTO organisation_change_set(id,revision,committed_at,actor_id,actor_display_name,kind,source,summary_arguments)
VALUES('00000000-0000-0000-0000-000000001000',0,CURRENT_TIMESTAMP,'00000000-0000-0000-0000-000000001001',
    'Configured test owner','BASELINE','ADMINISTRATOR_EDIT','{}');
INSERT INTO organisation_history_checkpoint(revision,reason,schema_version,payload)
VALUES(0,'BASELINE',1,'{"schemaVersion":1,"state":{"setup":{"ownerUserId":"00000000-0000-0000-0000-000000001001","jobRoleId":"00000000-0000-0000-0000-000000001002","teamId":null},"people":[],"positions":[],"teams":[],"jobRoles":[],"fieldDefinitions":[]}}');
INSERT INTO organisation_history_checkpoint_fragment(revision,reason,fragment_index,schema_version,byte_length,sha256,payload)
SELECT revision,reason,0,1,octet_length(convert_to(payload::text,'UTF8')),encode(sha256(convert_to(payload::text,'UTF8')),'hex'),convert_to(payload::text,'UTF8')
FROM organisation_history_checkpoint;
UPDATE organisation_history_checkpoint c
SET payload=jsonb_build_object('schemaVersion',1,'fragmentCount',1,'byteLength',f.byte_length,'sha256',f.sha256)
FROM organisation_history_checkpoint_fragment f WHERE c.revision=f.revision AND c.reason=f.reason;
INSERT INTO organisation_history_cursor(id,revision,active_change_set_id,active_revision)
VALUES(1,0,'00000000-0000-0000-0000-000000001000',0);
