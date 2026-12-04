# Final preview verification

Official module requirements match the earlier document: 45 table-listed use cases, minimum 36, selected 40 (88.9%). Five unclaimed use cases are named in the checklist.

## Passed on Windows

- Fresh ZIP extraction: CareerUp.exe starts its included Java runtime and bundled MySQL 8.4 server; careerup_final reports database UP.
- 84 existing authentication, retrieval, search, pagination, company-scope and advisor-assignment checks.
- 106 final-workflow checks covering profiles, portfolio applications, duplicates, recruiter stages, invitations, messages, CSRF, ownership, recommendations, social actions, registration, company verification/showcases, company publishing, categories, reports and opportunity visibility.
- 26 upload/access/retry checks: real PNG upload, byte ranges, empty/invalid/oversized files, role denial, CSRF and concurrent retry protection.
- 4 direct-MySQL checks: inserted rows appear; hidden/draft rows disappear; exact lookup cannot bypass visibility.
- Full Stop/Start preserved application status, messages and uploaded bytes. The bundled demo image is served by the packaged build.
- Actual packaged Rebuild completed frontend and Maven builds with prepared local build caches. Application data and uploaded bytes remained afterward.
- Desktop dark-theme pages and a phone-width viewport were inspected. The eight-page PDF was rendered and reviewed.

## Limits and rehearsal

Rehearse each selected use case using the walkthrough and mark the CSV checklist. Automated checks are not a guarantee of a grade or a substitute for that rehearsal.
Mac scripts are included, but live Mac execution was not tested here. First Mac setup and first source rebuild can require internet for official dependencies.
Real MP4/WebM fixture tests were not completed because optional fixtures were unavailable. Format/size rejection checks ran; the existing Sprint 5 video-upload implementation was preserved. Test your actual MP4/WebM before presenting video; playback is not claimed as newly verified by these tests.

The ZIP excludes .local databases, credentials, logs, user uploads, node_modules, build caches and Git metadata. Test records are not shipped. Nothing was uploaded or pushed to GitHub.
