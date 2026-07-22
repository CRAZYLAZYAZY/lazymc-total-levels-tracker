package com.lazymc.totallevelstracker;

/**
 * Inverse of vanilla's level-to-total-XP curve (three piecewise quadratics), so a raw lifetime
 * XP total can be converted back into "the level you'd be at if that XP had never been spent or
 * lost" - the whole point of tracking a total that only ever grows.
 */
final class ExperienceLevelMath {
    private ExperienceLevelMath() {
    }

    static int levelForTotalXp(long total) {
        if (total <= 352) {
            return (int) Math.floor(Math.sqrt(total + 9.0) - 3.0);
        } else if (total <= 1507) {
            return (int) Math.floor(81.0 / 10.0 + Math.sqrt((2.0 / 5.0) * (total - 7839.0 / 40.0)));
        } else {
            return (int) Math.floor(325.0 / 18.0 + Math.sqrt((2.0 / 9.0) * (total - 54215.0 / 72.0)));
        }
    }
}
