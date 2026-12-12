# DignityLoop

**Give More. Waste Less. Change Lives.**

An Android app that connects donors with people in need. Donors share new or gently used clothes, shoes, books, school bags, toys and household essentials, and receivers request them for free.

## Features

- **Accounts:** splash, login and registration with input validation; Donor, Receiver and Admin roles; editable profiles; salted password hashing.
- **Donors:** post items with a photo, category, condition, quantity and description; edit or delete listings; approve or decline requests; mark items as handed over.
- **Receivers:** browse with search and category filters, request items with a message, track request status (Pending, Approved, Completed, Closed), report inappropriate listings.
- **Admin:** dashboard with impact stats; manage users (deactivate or delete), listings (review reports, remove or restore) and requests.
- **Other:** in-app notifications, donation history, community and personal impact stats.
- **Online:** every login, registration, listing, photo, request and notification is stored in a shared TiDB Cloud database, so all phones see the same data. The app needs internet; without it, screens show a message with a Retry button.
- **Animations:** shimmering skeleton loaders, list entrance effects, counting stats, screen slide transitions, button spinners and press feedback.

## Community rules

- New and gently used items are welcome.
- Damaged, dirty or unusable items are not accepted.
- All donations are free. This is not a selling platform.

## Tech stack

Android Studio, Java, XML layouts, Material 3, RecyclerView, SharedPreferences, MySQL Connector/J talking directly to TiDB Cloud (MySQL-compatible) over TLS.

## Build

1. Open the project in Android Studio.
2. Create `tidb.properties` in the project root with your TiDB Cloud connection (required; tables are created automatically on first run):
   ```
   host=...
   port=4000
   user=...
   password=...
   database=dignityloop
   ```
3. Optional: to build a signed release, create `keystore.properties` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.
4. Run the `app` configuration, or run `./gradlew assembleRelease`.

`tidb.properties`, `keystore.properties` and `*.jks` are gitignored.

> **Security note:** this is a demo setup. The app connects straight to the database, so the credentials are compiled into the APK and anyone who unpacks it can read them. For a real launch, put a small backend API between the app and the database.

Default admin: `admin@dignityloop.com` / `Admin@123` (change it after first login).

## Download

The signed APK is attached to the latest release on GitHub.

## Tests

- `./gradlew testDebugUnitTest` runs the validation and password-hashing unit tests.
- `./gradlew connectedDebugAndroidTest` runs the donation-flow tests against the online database on a device or emulator (it creates throwaway accounts and deletes them afterwards).
