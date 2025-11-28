public class Player {
    public float x;
    public float y;
    public String username;
    public int r = 0;
    public int g = 0;
    public int b = 0;
    public float angle;
    public int wins;
    public boolean isPlayer;
    public int level;        // Player's current level
    public int consecutiveWins = 0;  // Track consecutive wins
    public int consecutiveLosses = 0; // Track consecutive losses
    public long lastProjectileTime = 0; // Time of last projectile fired
    public float projectileSpeed = 5.0f; // Base projectile speed
    public float projectileCooldown = 500; // Base cooldown in milliseconds

    public Player(String username, String color, float x, float y, float angle, int wins, int level) {
        this.username = username;
        setColor(color);
        this.x = x;
        this.y = y;
        this.angle = angle;
        this.wins = wins;
        this.level = level;
        this.isPlayer = !username.equals("<>");
    }

    void setColor(String color) {
        if(color.equals("blue"))
            this.b = 255;
        else if (color.equals("red"))
            this.r = 255;
        else if (color.equals("green"))
            this.g = 255;
        else if (color.equals("orange")) {
            this.r = 255;
            this.g = 165;
        }
    }
}