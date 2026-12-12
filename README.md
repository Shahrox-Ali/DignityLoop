# DignityLoop

**Give More. Waste Less. Change Lives.**

An Android app that connects donors with people in need. Donors share new or gently used clothes, shoes, books, school bags, toys and household essentials, and receivers request them for free.

## Features

- **Accounts:** splash, login and registration with input validation; Donor, Receiver and Admin roles; editable profiles; salted password hashing.
- **Donors:** post items with a photo, category, condition, quantity and description; edit or delete listings; approve or decline requests; mark items as handed over.
- **Receivers:** browse with search and category filters, request items with a message, track request status (Pending, Approved, Completed, Closed), report inappropriate listings.
- **Admin:** dashboard with impact stats; manage users (deactivate or delete), listings (review reports, remove or restore) and requests.
- **Other:** in-app notifications, donation history, community and personal impact stats.
- **Storage:** a local SQLite database, mirrored to TiDB Cloud over JDBC.

## Community rules

- New and gently used items are welcome.
- Damaged, dirty or unusable items are not accepted.
- All donations are free. This is not a selling platform.

## Tech stack

Android Studio, Java, XML layouts, Material 3, RecyclerView, SQLite, SharedPreferences, MySQL Connector/J (TiDB Cloud).

## Build

1. Open the project in Android Studio.
2. Optional: to enable cloud sync, create `tidb.properties` in the project root:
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

## Download

The signed APK is attached to the latest release on GitHub.

## Tests

- `./gradlew testDebugUnitTest` runs the validation and password-hashing unit tests.
- `./gradlew connectedDebugAndroidTest` runs the database and donation-flow tests on a device or emulator.
