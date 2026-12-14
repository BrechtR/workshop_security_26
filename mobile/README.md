# The mobile app (step 2)

This is **not a buildable app**. It is the part of our Android app that matters for the threat model:
the configuration that ships inside the APK, the network rules and the code that logs in and calls the API.
Everything in this folder ends up on the phone of the user, and so on the desk of an attacker:
an APK unpacks with one command (`apktool d invoices.apk`).

| File | What it is |
|---|---|
| `app/src/main/assets/config.json` | Settings that ship inside the app |
| `app/src/main/AndroidManifest.xml` | App manifest |
| `app/src/main/res/xml/network_security_config.xml` | Which certificates and protocols the app accepts |
| `app/src/main/java/.../AuthClient.kt` | Login |
| `app/src/main/java/.../Session.kt` | What the app remembers after login |
| `app/src/main/java/.../InvoiceApi.kt` | Calls to `/api/mobile/invoices` through the API gateway |

In a real project the static scan of every build is **MobSF** (Mobile Security Framework), on the source in the PR build
and on the signed APK before release. In this lab, Semgrep rules in `semgrep/mobile-rules.yml` play that role.
