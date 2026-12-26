# Release checklist

Do not mark a gate complete without evidence from the candidate commit.

- [ ] Android unit tests, lintDebug and lintRelease; no suppressed errors
- [ ] Rust tests, clippy, rustfmt and RustSec audit
- [ ] Resolved Android release dependency vulnerability and license review
- [ ] SFTP first trust, changed host key rejection before authentication, FTPS valid/invalid certificate and hostname cases
- [ ] SMB encrypted transfers, interruption, cancellation, conflict handling and verified move
- [ ] Archive traversal, symlink and expansion limits; URI access boundaries
- [ ] Local/remote previews, Trash restore and permanent-delete confirmation, biometric lock
- [ ] Native rebuild, supported ABI coverage and 16 KB ELF/package alignment; test on 16 KB device/emulator
- [ ] Startup, memory, scrolling and large-file stress tests on real devices
- [ ] Signed release AAB, upload key custody and release install test
- [ ] Play Console restricted permissions, privacy policy, data safety, testing and listing assets

The local Docker fixtures contain disposable test credentials; keep them isolated from public networks and never use production data. No test fixture credentials belong in the APK.
