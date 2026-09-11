# Security and privacy

Do not include credentials, browser profiles, account screenshots, authentication responses, or device logs in issues or pull requests. Report reproducible problems with synthetic data and redact personal information.

Local SDK configuration, environment files, keystores, private keys, build output, APKs, and diagnostic artifacts are excluded from Git. Precompiled APKs are distributed through GitHub releases.

The public source does not load a private update key. Updates use the public GitHub manifest and this repository's release assets, with integrity, package identity, architecture, and signing-certificate checks before installation. HTTPS is required.

Each user signs into their own ChatGPT account. No shared account session or OpenAI API key is shipped. ChatGPT can change its website and authentication behavior independently of this client.
