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

## Transfer Workspace Ownership Security Review — 2026-12-15

**Scope:** Read-only review of ownership transfer, related workspace leave/removal operations, exception handling, and their integration and transaction tests.

### Findings

| # | Severity | File | Lines | Vulnerability | Confidence |
|---|----------|------|-------|---------------|------------|
| 1 | ⚪ LOW | `backend/src/test/java/com/shipyard/workspace/WorkspaceControllerIntegrationTests.java`; `backend/src/test/java/com/shipyard/workspace/WorkspaceServiceTransactionTests.java` | 692-861; 140-164 | No test runs competing ownership transfers, leave operations, or member removal concurrently. Existing transfer integration tests are sequential, and the rollback test does not run competing transactions. | 10/10 |

### Positive findings

- `WorkspaceService.transferWorkspaceOwnership()` acquires a pessimistic workspace write lock before reading membership roles. Only an OWNER may proceed; self-transfer is rejected, and missing workspaces or target memberships follow the expected 404 handling.
- Both role changes are made to managed memberships in one transactional service method. `WorkspaceMembership.changeRole()` rejects null roles, and the rollback test verifies both original roles through JDBC after a forced post-flush failure.
- The requester becomes ADMIN and the target becomes OWNER. An existing OWNER target is permitted and remains OWNER.
- Transfer, leave, and member removal acquire the same workspace write lock, serializing these operations for a workspace.
- The controller validates the request and returns no entities. Tests cover success and persisted role state for MEMBER, ADMIN, and OWNER targets; authorization denials; self-transfer; missing workspace/member; authentication; and invalid or missing target IDs.
- Exception responses use the established API error handling; no internal exception details or sensitive user data are exposed by the transfer response.

**Verdict:** APPROVE. No blocking security or correctness issue was found. The LOW finding is a concurrency-test coverage gap; the implementation uses shared pessimistic locking, but competing operations are not directly tested.

The ownership-transfer integration cases are `ownerTransfersOwnershipToMember()`, `ownerTransfersOwnershipToAdmin()`, `ownerTransfersOwnershipToAnotherOwner()`, `adminCannotTransferOwnership()`, `memberCannotTransferOwnership()`, `nonMemberCannotTransferOwnership()`, `ownerCannotTransferOwnershipToThemselves()`, `transferOwnershipToMissingWorkspaceReturnsNotFound()`, `transferOwnershipToMissingMemberReturnsNotFound()`, `unauthenticatedRequestCannotTransferOwnership()`, `invalidTargetUserIdIsRejected()`, and `missingTargetUserIdIsRejected()`. The rollback case is `ownershipTransferRollsBackWhenFailureOccursAfterRoleChangesAreFlushed()`.
