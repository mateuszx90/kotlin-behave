# Publishing kotlin-behave to Maven Central

This guide covers the complete setup for publishing kotlin-behave to Maven Central via Sonatype.

## Prerequisites

- GPG key pair for signing artifacts
- Sonatype JIRA account with project approval
- GitHub repository with push access

## Step 1: Sonatype Registration

1. Create a Sonatype JIRA account at https://issues.sonatype.org/
2. Create a new issue in the [Community Namespace Project](https://issues.sonatype.org/projects/OSSRH)
3. Request namespace: `io.mcol.kotlin-behave`
4. Wait for approval (typically 24-48 hours)
5. Note your credentials for later use

## Step 2: GPG Key Setup

If you don't have a GPG key, generate one:

```bash
gpg --full-generate-key
# Choose: RSA, 4096 bits, no expiration, user email mateuszx90@gmail.com

# List your keys
gpg --list-keys

# Export public key (upload to keyserver later)
gpg --armor --export <KEY_ID> > public-key.asc

# Export secret key (encode for GitHub)
gpg --armor --export-secret-keys <KEY_ID> | base64 > secret-key-base64.txt
```

Upload public key to OpenPGP keyserver:

```bash
gpg --send-keys <KEY_ID> --keyserver keyserver.ubuntu.com
# or
gpg --send-keys <KEY_ID> --keyserver keys.openpgp.org
```

## Step 3: GitHub Secrets Configuration

Add the following secrets to your GitHub repository (Settings > Secrets and variables > Actions):

### 1. Sonatype Credentials

```
SONATYPE_USERNAME: <your-sonatype-username>
SONATYPE_PASSWORD: <your-sonatype-password>
```

### 2. GPG Signing Credentials

```
GPG_PRIVATE_KEY: <base64-encoded-secret-key>
GPG_PASSPHRASE: <your-gpg-passphrase>
SIGNING_KEY_ID: <last-8-hex-digits-of-your-key-id>
SIGNING_PASSWORD: <your-gpg-passphrase>
```

Example of encoding the secret key:

```bash
# Read the base64-encoded secret key you created earlier
cat secret-key-base64.txt
# Copy output and paste as GPG_PRIVATE_KEY
```

## Step 4: Local Testing (Optional)

Test the publishing setup locally before pushing:

```bash
# Create gradle.properties in ~/.gradle/ with:
# sonatypeUsername=<your-username>
# sonatypePassword=<your-password>
# signing.keyId=<KEY_ID>
# signing.password=<passphrase>
# signing.secretKeyRingFile=/path/to/secring.gpg

# Export your secret key ring for local testing
gpg --export-secret-keys --output ~/.gnupg/secring.gpg

# Test publish to snapshot
./gradlew publishSonatypeSnapshotsPublicationToSonatypeSnapshotsRepository \
  -Psigning.keyId=<KEY_ID> \
  -Psigning.password=<PASSPHRASE> \
  -Psigning.secretKeyRingFile=~/.gnupg/secring.gpg
```

## Step 5: Release Process

### Automatic (GitHub Actions)

1. Update version in branch
2. Update CHANGELOG.md
3. Commit and push: `git commit -am "chore: release v1.0.0"`
4. Create GitHub Release from tag:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
5. Go to GitHub → Releases → "Create a new release"
6. Set tag to `v1.0.0` and publish
7. Workflow automatically publishes to Sonatype staging + auto-releases

### Manual (Local)

```bash
# Update versions
sed -i 's/version = "1.0.0"/version = "1.0.1"/' */build.gradle.kts

# Commit
git commit -am "chore: release v1.0.1"
git tag v1.0.1

# Publish (requires GitHub secrets set up locally via gradle.properties)
./gradlew publish -Pbuild.release

# Push tag to trigger workflow (or publish already happened)
git push origin main v1.0.1
```

## Step 6: Sonatype Staging & Release

After the GitHub Action workflow completes:

1. Go to https://s01.oss.sonatype.org/
2. Log in with your Sonatype credentials
3. Click "Staging Repositories"
4. Find your repository (`iomcolkotlinbehave-XXXX`)
5. Select it and click "Close" (this validates the POM and signatures)
6. Once closed, click "Release" to promote to Maven Central

**Note:** The workflow is configured for auto-release, so steps 5-6 happen automatically.

To verify the release:

```bash
# Wait ~10 minutes for sync to Maven Central
mvn dependency:get -Dartifact=io.mcol.kotlin-behave:core:1.0.0

# Or check online
# https://mvnrepository.com/artifact/io.mcol.kotlin-behave/core/1.0.0
# https://central.sonatype.com/artifact/io.mcol.kotlin-behave/core/1.0.0
```

## Troubleshooting

### "Invalid POM" error

- Check that all required POM fields are set (URL, developers, license, SCM)
- Verify that the version follows semantic versioning

### "Signature validation failed"

- Ensure your GPG key is uploaded to a public keyserver
- Verify the key ID and passphrase are correct
- Check that `SIGNING_KEY_ID` matches your actual key ID

### "Namespace not approved"

- Verify your Sonatype JIRA ticket was marked as resolved/approved
- Check the email associated with your Sonatype account
- Try using a different namespace if `io.mcol.*` is still not approved

### Workflow fails on GitHub

1. Check the workflow logs: GitHub → Actions → Release workflow
2. Verify all secrets are set correctly (no typos)
3. Ensure GPG passphrase is correct
4. Test locally first with gradle.properties

## Snapshot Publishing

The `.github/workflows/release.yml` also publishes snapshots to Sonatype snapshots repository on every merge to main (optional feature to add).

To enable, modify the workflow to also run on push to main:

```yaml
on:
  push:
    branches: [main]
    tags: [v*]
  release:
    types: [published]
```

## Version Management

Current version: **1.0.0** (for public API launch)

Next versions should follow semantic versioning:

- `1.0.1` — Bug fixes, no API changes
- `1.1.0` — New features, backward compatible
- `2.0.0` — Breaking changes

Update versions in:

1. Each module's `build.gradle.kts`
2. CHANGELOG.md
3. Git tag (when releasing)

The release workflow automatically extracts version from the git tag (`v1.0.0` → `1.0.0`).

## References

- [Sonatype OSSRH Guide](https://central.sonatype.org/publish/publish-guide/)
- [Maven Central Publishing](https://maven.apache.org/plugins/maven-gpg-plugin/usage.html)
- [Gradle Publishing Plugin](https://docs.gradle.org/current/userguide/publishing_maven.html)
- [GitHub Actions GPG Import](https://github.com/crazy-max/ghaction-import-gpg)
