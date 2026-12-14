ALTER TABLE workspace_invitations
    DROP CONSTRAINT ck_workspace_invitations_accepted_at;

ALTER TABLE workspace_invitations
    ADD CONSTRAINT ck_workspace_invitations_accepted_at CHECK (
        (status = 'ACCEPTED' AND accepted_at IS NOT NULL AND accepted_at < expires_at)
        OR (status <> 'ACCEPTED' AND accepted_at IS NULL)
    );
