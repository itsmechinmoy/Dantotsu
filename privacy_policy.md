# Privacy Policy & Terms of Service

Last Updated: Dec 5, 2026

## Introduction
This Privacy Policy describes how we collect, use, and handle your information when you use Dantotsu. We are committed to protecting your privacy and ensuring transparency about our data practices.

## Information We Collect

### Crash Reports and Analytics
We use Firebase Crashlytics to collect crash reports and technical information about your device to improve app stability and performance. This may include:
- Device type and model
- Operating system version
- Time and date of crashes
- Technical crash information
- App version
- Your AniList username (for crash reports)
- Anonymous Country-level geolocation data

Crash reports are associated with your AniList username to allow us to contact you if we need additional information about a specific issue. However, you can choose to anonymize your crash reports through the app settings, which will remove your AniList username from the reports.

Firebase Analytics collects anonymous usage data, including country-level geolocation information. This helps us understand how Dantotsu is being used across different regions.

### Third-Party Authentication and Integration
Dantotsu allows you to connect with the following third-party services (only the services you enable are contacted):
- AniList
- MyAnimeList
- MangaBaka
- Comick
- Discord

When connecting tracking services (AniList, MyAnimeList, MangaBaka, and Comick), Dantotsu reads and, when you update an entry, writes your anime, manga, or novel lists, reading/watching progress, and scores/ratings to the connected service. OAuth sign-in happens through the service's own login page, so Dantotsu never sees your password.

When using Discord Rich Presence (RPC) functionality (optional, off unless enabled), the app shares your active watching or reading status with Discord (through optional Discord sign-in or the Discord app on your device), including:
- The title you are watching or reading
- The current episode or chapter number (and playback timestamps when watching)

This information is only shared while you are actively using Dantotsu and have Discord RPC enabled.

While we facilitate these connections, we do not store your login credentials or tokens on Dantotsu servers. Authentication tokens are stored locally on your device only, and logging out of a service or uninstalling the app removes them. Please note that these third-party services handle your data according to their own policies, which we encourage you to review:
- [AniList Terms & Privacy](https://anilist.co/terms)
- [MyAnimeList Privacy Policy](https://myanimelist.net/about/privacy_policy)
- [MangaBaka](https://mangabaka.org)
- [Comick](https://comick.dev)
- [Discord Privacy Policy](https://discord.com/privacy)

### Comments & Media Uploads
Our in-house comments API (`api.dantotsu.app`) uses your AniList authentication token for verification purposes when you authenticate. While this token is verified, it is never stored on our servers. We only store:
- Your AniList ID (for authentication)
- Profile picture URL
- Comments you post
- Your upvotes on comments

If you choose to attach local images to comments or AniList markdown posts, the selected file is uploaded anonymously to external image hosts without sending your AniList credentials.

We do not track or store:
- Your AniList, MyAnimeList, MangaBaka, Comick, or Discord authentication tokens on our servers
- Content you view or watch
- Browsing history
- Watch history
- Personal information beyond what's listed above

## How We Use Your Information

### Crash Reports and Analytics
We use crash reports and analytics to:
- Identify and fix technical issues
- Improve app stability
- Enhance user experience
- Contact users about specific crash issues when necessary
- Understand app usage patterns across different regions

You can control your privacy preferences:
- Anonymize crash reports through app settings
- Control app permissions through your device settings

### Comments System
We use comment data to:
- Display your comments to other users
- Show upvote counts
- Associate comments with your profile

## Data Storage and Security
- Authentication tokens are stored locally on your device
- Comment data is stored securely on our servers
- We implement appropriate security measures to protect your information

## Data Sharing
We do not sell or share your personal information with third parties except:
- When required by law
- To provide the core functionality of the app through our integrated services

## Your Rights and Data Protection
Under the General Data Protection Regulation (GDPR) and other data protection laws, you have certain rights regarding your personal data. You can:
- Access your comment data
- Request deletion of your comments and associated data

To exercise these rights or request deletion of your data, you can contact the developer:
- On AniList: "rebelonion"
- On Discord: "@rebelonion"

While we don't have an automated process for data deletion, we will process your request manually as soon as possible.

## Children's Privacy
Our service is not directed to children under 13. We do not knowingly collect personal information from children under 13.

## Changes to This Privacy Policy
We may update this Privacy Policy from time to time. We will notify you of any changes by posting the new Privacy Policy on this page and updating the "Last Updated" date.

## Terms of Service
By downloading, installing, or using Dantotsu, you agree to:
- Use the app in compliance with all applicable laws.
- Not use the app to infringe on copyrighted content.
- Take full responsibility for any third-party extensions or services you choose to install or use.
- Understand that the developer(s) are not responsible for third-party extensions or user actions.

Dantotsu does not host, provide, distribute, or endorse any unauthorized streaming content or third-party extensions, and provides integrations only with supported tracking and metadata APIs.

## Contact Us
If you have any questions about this Privacy Policy, please contact us via:
- GitHub: [Dantotsu Issues](https://git.rebelonion.dev/rebelonion/Dantotsu/issues)
- Discord: "@rebelonion"
- AniList: "rebelonion"
