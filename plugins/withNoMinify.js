// Release builds without R8 minification or resource shrinking (DECISIONS D85).
// R8 stripped classes that the ML Kit document scanner reaches by reflection, so "Scan receipt"
// failed in release builds only (NullPointerException in ML Kit's internal logger). The APK is
// sideloaded, so the extra size doesn't matter, and debug and release now run the same code.
const { withGradleProperties } = require('expo/config-plugins');

const PROPS = {
  'android.enableMinifyInReleaseBuilds': 'false',
  'android.enableShrinkResourcesInReleaseBuilds': 'false',
};

module.exports = function withNoMinify(config) {
  return withGradleProperties(config, (cfg) => {
    cfg.modResults = cfg.modResults.filter((p) => !(p.type === 'property' && p.key in PROPS));
    for (const [key, value] of Object.entries(PROPS)) {
      cfg.modResults.push({ type: 'property', key, value });
    }
    return cfg;
  });
};
