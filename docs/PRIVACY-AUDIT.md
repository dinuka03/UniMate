# Phase 09 repository privacy audit

**Release blocker.** The private timetable is still reachable from the remote Phase 07 feature branch. The audit used Git object identifiers, paths, references, artifact metadata and hashes without publishing or inspecting the timetable contents.

| Finding | Evidence |
| --- | --- |
| Introducing commit | `0af828e0ed85f4873416c495d269fad1a6e1ba31` |
| Historical path | `references/B24Sem04_Timetable_IT_V6_0.pdf` |
| Private blob | `67f243dc5b486be5b9508cf6665867a27772c318` |
| Affected advertised remote ref | `refs/heads/feature/student-productivity` |
| Affected local branch and tracking ref | `refs/heads/feature/student-productivity`, `refs/remotes/origin/feature/student-productivity` |
| Other local refs containing the blob | See the checkpoint references below |
| Clean branch ancestry for the private blob | `main`, `develop`, approved Phase 08 `2414e8afbc0e451b20e413be2562b8a8edb95908`, and the other advertised feature branches |
| Other history at the same path | `0dde2847ad9914f5abe8b8d1a2a879e8db840e9e` introduced the empty blob `e69de29bb2d1d6434b8b29ae775ad8c2e48c5391`. Phase 08 removed that placeholder. |
| Tags and pull requests | Remote listing had no tags or advertised pull-request refs. Cached or internal references cannot be ruled out by that listing. |
| Artifacts and LFS | No candidate personal-document, backup, key or report entries were found in the inspected APKs. The local generated PDF has a different hash from the private PDF. Git LFS reported no reachable tracked files and the local LFS object store had no files. GitHub returned zero available releases. Orphan server-side LFS objects and inaccessible assets were outside the evidence. |
| Other sensitive material | Reachable history was screened for common document, backup, credential, signing-key and build-artifact paths and common private-key/token patterns. No additional candidate was found in the inspected refs. This was a targeted check. |

Local checkpoint refs reaching the blob at audit time:

- `refs/codex/turn-diffs/captures/1796531611537/cabd3da3-7b01-4895-b2c5-29c15cc12095/base`
- `refs/codex/turn-diffs/checkpoints/10e5505f6a55486e1586f18b330397e4/4622443c4ead805f15ab222126298522/1796506164068/ed8706f4-fc95-474b-96aa-395ba514408b`
- `refs/codex/turn-diffs/checkpoints/27c3ac68aa6e0bad6afb54d7f8a94db0/f90394bcf8725ff5d5be726feda2a3cb/1796531337560/09e5e7c4-25af-432c-a502-0798998c2e99`

The introducing commit also appeared in local reflog entries. Phase 08 integration used a single-ref push after checking that the blob was absent from the target ancestry. The Phase 09 branch uses the same clean ancestry. The actual timetable remains local and untracked. Phase 09 adds ignore rules for reference PDFs, portable backups, and additional private-key extensions.

The resumed verification confirmed that the local PDF still matches the historical private blob, that Git ignores the working file, and that no entry in any of the three rebuilt APKs matches its size and SHA-256. The pre-push remote audit on 11 December 2026 returned the exposed productivity branch at the introducing commit, the approved Phase 08 commit on `develop`, and no `feature/testing-optimization` branch. The historical exposure remains a release blocker.

## Remediation plan awaiting separate authorization

See the [separate approval request](PRIVACY-REMEDIATION-APPROVAL.md) for the exact leased branch update, backup and verification procedures.

1. Coordinate with the repository owner and collaborators. Freeze updates to the affected branch. Save an encrypted restricted local backup of the repository and record the current remote refs. Preserve the original timetable separately in user-controlled storage outside tracked repository content. Confirm its checksum against the local copy before changing references.
2. This audit found a single advertised remote ref where the private blob is reachable. The affected tip adds the PDF to otherwise approved Phase 07 history. If the owner can retire that feature branch, an explicitly approved ref deletion or replacement with the corresponding clean tip can remove that advertised reference. A path-based `git-filter-repo` rewrite is appropriate if affected history must be retained or additional affected refs are discovered. Run any rewrite in a fresh restricted clone, accounting for every historical path and affected ref.
3. Save an old-to-new commit and ref map and compare the sanitized feature history with the approved clean tips. The known clean branches can keep their existing hashes if the operation is confined to the affected branch. Confirm any replacement baseline hash with the owner before integrating it.
4. After separate approval, update only the affected remote refs, recheck the real blob across remote refs and tags, and coordinate any GitHub Support request for cached views or pull-request references. Ask collaborators to clean affected clones and check forks. A GitHub-side cleanup does not erase other people’s copies. The owner of the local checkpoint tooling must review its refs and reflogs before any separately approved cleanup.
5. Keep ignore-file protections in place and add a repository-level check or pre-receive policy for sensitive file extensions and credentials before distribution. Avoid blanket staging and inspect new commits for the private blob before pushing.

No history rewrite, force push, remote deletion, or visibility change was performed. [GitHub’s sensitive-data removal guidance](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/removing-sensitive-data-from-a-repository)
