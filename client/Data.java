import java.util.Set;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

enum Response {
    NOTHING,
    DONE,
    ERROR,
    SWITCH,
}

public class Data {
    public Lock lock = new ReentrantLock();
    public Condition waitHandler = lock.newCondition();
    public Condition waitScreen = lock.newCondition();
    public State option;
    
    public char keyJogo;
    public float mouseX, mouseY;
    public boolean mousePressed;

    public Response response = Response.NOTHING;

    public String username = "";
    public String password = "";
    public Set<Tuple<String, Integer>> leaderboard;
    public ConnectionManager connectionManager;
    
    public void setConnectionManager(ConnectionManager cm) {
        this.connectionManager = cm;
    }
}