public class Modifier {
    public float x;
    public float y;
    public String type; // "green", "red", "blue", "orange"
    public int r = 0;
    public int g = 0;
    public int b = 0;
    
    public Modifier(float x, float y, String type) {
        this.x = x;
        this.y = y;
        this.type = type;
        setColor(type);
    }
    
    private void setColor(String type) {
        if(type.equals("green")) {
            this.g = 255;
        } else if(type.equals("red")) {
            this.r = 255;
        } else if(type.equals("blue")) {
            this.b = 255;
        } else if(type.equals("orange")) {
            this.r = 255;
            this.g = 165;
        }
    }
}