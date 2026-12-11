# Approval request for targeted timetable history remediation

**Decision requested.** Approve replacing only `origin/feature/student-productivity` with the approved Phase 07 commit, backed by a verified restricted backup and an exact-value Git lease. Approve local cleanup separately after the repository owner and Codex checkpoint owner confirm which local work may be retired. These operations are proposed for a later authorized turn.

## Evidence and scope

| Item | Identity |
| --- | --- |
| Affected remote branch | `refs/heads/feature/student-productivity` on `origin` |
| Affected local branch and tracking ref | `refs/heads/feature/student-productivity`, `refs/remotes/origin/feature/student-productivity` |
| Approved Phase 07 tip and proposed replacement | `a08d3ca77fcd1c00d93f2ea684948c3fabfb32d2` |
| Affected tip | `0af828e0ed85f4873416c495d269fad1a6e1ba31` |
| Private PDF blob | `67f243dc5b486be5b9508cf6665867a27772c318` |
| Historical path | `references/B24Sem04_Timetable_IT_V6_0.pdf` |

The remote tip is one commit beyond the approved Phase 07 tip. That commit has one parent and adds the binary PDF at the historical path as its only tree change. The empty placeholder at the same path in `0dde2847ad9914f5abe8b8d1a2a879e8db840e9e` has a different blob ID and was subsequently removed. The private blob is absent from `main`, `develop`, and local Phase 09 checkpoint ancestry. The live remote currently advertises no tags.

The earlier audit identified the local checkpoint references below. On 11 December 2026, `git for-each-ref --contains 0af828e0ed85f4873416c495d269fad1a6e1ba31` returned only the local productivity branch and its tracking ref. The introducing commit still appears in the local reflog history. Recheck refs and reflogs before any cleanup because the checkpoint store changes across turns.

- `refs/codex/turn-diffs/captures/1796531611537/cabd3da3-7b01-4895-b2c5-29c15cc12095/base`
- `refs/codex/turn-diffs/checkpoints/10e5505f6a55486e1586f18b330397e4/4622443c4ead805f15ab222126298522/1796506164068/ed8706f4-fc95-474b-96aa-395ba514408b`
- `refs/codex/turn-diffs/checkpoints/27c3ac68aa6e0bad6afb54d7f8a94db0/f90394bcf8725ff5d5be726feda2a3cb/1796531337560/09e5e7c4-25af-432c-a502-0798998c2e99`

## Proposed operations after approval

1. Freeze the affected branch with collaborators. Record advertised heads, tags and pull refs, local refs, and reflogs. In owner-controlled encrypted storage outside the workspace, preserve a restricted full repository snapshot including local refs and reflogs. Store and checksum the original PDF separately. Verify that the snapshot can open, the two branch tips resolve and the PDF checksum matches before changing a ref. A bundle can supplement the snapshot, but reflog-only objects require the full snapshot.
2. From a restricted clone, verify the exact old tip, its sole parent and changed path, and run `git rev-list --objects a08d3ca77fcd1c00d93f2ea684948c3fabfb32d2` to confirm the private blob is absent. If the branch has moved or another affected ref is found, stop and revise the plan. Retargeting one branch preserves the approved commit IDs, so a repository-wide filter operation is unnecessary for the identified exposure.
3. With explicit approval for the targeted non-fast-forward update, run exactly:

   ```powershell
   git push --force-with-lease=refs/heads/feature/student-productivity:0af828e0ed85f4873416c495d269fad1a6e1ba31 origin a08d3ca77fcd1c00d93f2ea684948c3fabfb32d2:refs/heads/feature/student-productivity
   ```

   Only the affected branch tip changes. Record the old and new values and preserve the backup offline. If an operational rollback is needed, recover work locally from the restricted snapshot and consult the owner before any remote action that could restore exposure.
4. Re-enumerate all remote heads, tags and advertised pull refs. Use a fresh restricted clone to scan the fetched histories for the private blob ID and historical path and compare the unaffected refs to the saved map. The empty placeholder in known clean history is expected. Check relevant pull requests, cached commit pages and object access with the repository owner. Where repository controls cannot remove residual GitHub references or cached data, contact GitHub Support using the affected commit and blob IDs. Coordinate fork and clone cleanup and replacement of stale remotes. [GitHub sensitive-data removal guidance](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/removing-sensitive-data-from-a-repository)
5. If separately approved, and with the affected branch checked out nowhere, update the local branch and fetch only its named tracking ref using the following guarded operations. Verify affected checkpoint ref values again before any separately approved `git update-ref -d <exact-ref> <observed-tip>` operation. Coordinate reflog expiration or object pruning with workspace owners after inventorying any unrelated objects that rely on that retention. A sanitized fresh clone is the safer default for new work.

   ```powershell
   git update-ref refs/heads/feature/student-productivity a08d3ca77fcd1c00d93f2ea684948c3fabfb32d2 0af828e0ed85f4873416c495d269fad1a6e1ba31
   git fetch origin +refs/heads/feature/student-productivity:refs/remotes/origin/feature/student-productivity
   ```

6. Rescan local live refs and reflogs, verify the local original is still ignored and untracked, and record remaining cached copies or third-party clones as open until confirmed. Keep branch and APK privacy checks in the release checklist.
