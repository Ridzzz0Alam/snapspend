// Sign release **and debug** builds with the owner's own keystore (DECISIONS D79, D82).
// The keystore path and passwords are read at build time from Gradle properties named
// SNAPSPEND_RELEASE_* (kept in ~/.gradle/gradle.properties on the build PC, never in the repo).
// If they are missing, both fall back to the template debug key, as the Expo template does.
const { withAppBuildGradle } = require('expo/config-plugins');

const MARKER = '// snapspend-release-signing';

const SIGNING_CONFIG = `
        release { ${MARKER}
            if (project.hasProperty('SNAPSPEND_RELEASE_STORE_FILE')) {
                storeFile file(SNAPSPEND_RELEASE_STORE_FILE)
                storePassword SNAPSPEND_RELEASE_STORE_PASSWORD
                keyAlias SNAPSPEND_RELEASE_KEY_ALIAS
                keyPassword SNAPSPEND_RELEASE_KEY_PASSWORD
            }
        }`;

module.exports = function withReleaseSigning(config) {
  return withAppBuildGradle(config, (cfg) => {
    let gradle = cfg.modResults.contents;
    if (gradle.includes(MARKER)) return cfg;

    // 1. Add a `release` signing config after the template's `debug` one.
    const debugConfig = /(signingConfigs\s*\{\s*debug\s*\{[^}]*\})/;
    if (!debugConfig.test(gradle)) {
      throw new Error('withReleaseSigning: signingConfigs.debug not found in app/build.gradle');
    }
    gradle = gradle.replace(debugConfig, `$1${SIGNING_CONFIG}`);

    // 2. Debug builds use the owner's key too (D82): Expo's template debug.keystore is the same
    //    file in every Expo project, so Google refuses an OAuth client for it, and sharing one key
    //    lets a debug build install over a release build (and back) without wiping the app's data.
    const debugType = /(buildTypes\s*\{\s*debug\s*\{\s*)signingConfig signingConfigs\.debug/;
    if (!debugType.test(gradle)) {
      throw new Error('withReleaseSigning: debug buildType signingConfig not found in app/build.gradle');
    }
    gradle = gradle.replace(
      debugType,
      "$1signingConfig project.hasProperty('SNAPSPEND_RELEASE_STORE_FILE') ? signingConfigs.release : signingConfigs.debug",
    );

    // 3. Point the release build type at it (debug key if the properties are missing).
    const releaseType = /(buildTypes\s*\{[\s\S]*?release\s*\{[\s\S]*?)signingConfig signingConfigs\.debug/;
    if (!releaseType.test(gradle)) {
      throw new Error('withReleaseSigning: release buildType signingConfig not found in app/build.gradle');
    }
    gradle = gradle.replace(
      releaseType,
      "$1signingConfig project.hasProperty('SNAPSPEND_RELEASE_STORE_FILE') ? signingConfigs.release : signingConfigs.debug",
    );

    cfg.modResults.contents = gradle;
    return cfg;
  });
};
