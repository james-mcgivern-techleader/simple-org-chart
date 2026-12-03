TRUNCATE organisation_history_range_receipt_item, organisation_history_range_receipt,
    organisation_history_cursor, organisation_history_checkpoint_fragment, organisation_history_checkpoint, organisation_change_event,
    organisation_change_set, organisation_history_blob;
UPDATE application_setup SET owner_user_id=NULL, step='UNCLAIMED', job_role_id=NULL, team_id=NULL, organisation_revision=0 WHERE id=1;
DELETE FROM app_user;
DELETE FROM org_position;
DELETE FROM job_role;
DELETE FROM team;
DELETE FROM profile_field_option WHERE definition_id IN (SELECT id FROM profile_field_definition WHERE origin='CUSTOM');
DELETE FROM profile_field_definition WHERE origin='CUSTOM';
