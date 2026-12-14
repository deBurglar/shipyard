# Workspace Member Removal Security Review

**Scope:** Read-only security and correctness review of the workspace member removal endpoint and its integration tests.

## Finding

| # | Severity | File | Lines | Finding | Confidence |
|---|----------|------|-------|---------|------------|
| 1 | ⚪ LOW | `backend/src/main/java/com/shipyard/workspace/WorkspaceService.java` | 106-112 | The self-removal check precedes requester membership authorization. An authenticated non-member targeting their own user ID receives 400 rather than 403. | 9/10 |

**Recommended ordering:** Check workspace existence, then confirm requester membership, then reject self-removal, followed by role authorization. This preserves 403 for non-members and 400 for a workspace member attempting self-removal.

## Coverage notes

- Integration tests verify database deletion for OWNER removal of MEMBER/ADMIN and ADMIN removal of MEMBER.
- Tests cover OWNER, ADMIN, MEMBER, and non-member authorization outcomes; OWNER-protection; missing workspace and target; self-removal by OWNER; and unauthenticated access.
- Additional coverage would be useful for self-removal by MEMBER/ADMIN and non-member self-targeting, and for deletion rollback on repository failure.
- `WorkspaceService.removeWorkspaceMember()` is transactional.

No other blocking security or correctness issues were identified in the reviewed implementation.
