package com.fpsarena.game;

public enum GameMode {
    TDM("Team Deathmatch", "TDM", true, 50, 300, "Eliminate the enemy team. First to 50 kills wins."),
    FFA("Free For All", "FFA", false, 30, 300, "Every player for themselves. First to 30 kills wins."),
    DOMINATION("Domination", "DOM", true, 200, 360, "Capture and hold zones A, B, and C. First to 200 points wins."),
    GUN_GAME("Gun Game", "GG", false, 20, 360, "Advance through 20 weapons with every kill. First to finish wins.");

    public final String displayName;
    public final String shortName;
    public final boolean teamBased;
    public final int scoreLimit;
    public final int durationSeconds;
    public final String description;

    GameMode(String displayName, String shortName, boolean teamBased, int scoreLimit, int durationSeconds, String description) {
        this.displayName = displayName;
        this.shortName = shortName;
        this.teamBased = teamBased;
        this.scoreLimit = scoreLimit;
        this.durationSeconds = durationSeconds;
        this.description = description;
    }

    public static GameMode byName(String name) {
        for (GameMode m : values()) {
            if (m.name().equalsIgnoreCase(name) || m.shortName.equalsIgnoreCase(name)) {
                return m;
            }
        }
        return TDM;
    }
}
