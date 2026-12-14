CREATE TABLE workspace_invitations (
    id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    invitee_user_id UUID NOT NULL,
    inviter_user_id UUID NOT NULL,
    invited_email VARCHAR(255) NOT NULL,
    token_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    accepted_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_workspace_invitations PRIMARY KEY (id),
    CONSTRAINT uq_workspace_invitations_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_workspace_invitations_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces (id),
    CONSTRAINT fk_workspace_invitations_invitee_user FOREIGN KEY (invitee_user_id) REFERENCES users (id),
    CONSTRAINT fk_workspace_invitations_inviter_user FOREIGN KEY (inviter_user_id) REFERENCES users (id),
    CONSTRAINT ck_workspace_invitations_member_role CHECK (role = 'MEMBER'),
    CONSTRAINT ck_workspace_invitations_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    CONSTRAINT ck_workspace_invitations_accepted_at CHECK (
        (status = 'ACCEPTED' AND accepted_at IS NOT NULL)
        OR (status <> 'ACCEPTED' AND accepted_at IS NULL)
    )
);

CREATE INDEX ix_workspace_invitations_workspace_status
    ON workspace_invitations (workspace_id, status);

CREATE INDEX ix_workspace_invitations_invitee_status
    ON workspace_invitations (invitee_user_id, status);

CREATE UNIQUE INDEX uq_workspace_invitations_pending_workspace_invitee
    ON workspace_invitations (workspace_id, invitee_user_id)
    WHERE status = 'PENDING';
