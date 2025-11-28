import java.io.IOException;

/**
 * Classe responsável por gerir a comunicação entre o cliente e o servidor.
 * Trata das mensagens recebidas e enviadas, e implementa a lógica de controlo do jogo.
 */
public class Handler implements Runnable {
    private ConnectionManager connectionManager;
    private Keyboard keyboard;
    private Mouse mouse;
    private Data data;
    private Arena arena;
    private long lastProjectileTime = 0;
    private final long PROJECTILE_COOLDOWN = 200; // Tempo de recarga em milissegundos

    /**
     * Construtor da classe Handler.
     * 
     * @param connectionManager Gestor de conexão com o servidor
     * @param keyboard Gestor de teclado
     * @param mouse Gestor de rato
     * @param arena Estado da arena de jogo
     * @param data Dados partilhados
     */
    public Handler(ConnectionManager connectionManager, Keyboard keyboard, Mouse mouse, Arena arena, Data data) {
        this.connectionManager = connectionManager;
        this.keyboard = keyboard;
        this.mouse = mouse;
        this.arena = arena;
        this.data = data;
        this.data.setConnectionManager(connectionManager);
    }

    /**
     * Método principal executado pela thread.
     * Gere o ciclo de comunicação com o servidor e controlo do jogo.
     */
    public void run() {
        while (true) {
            try {
                data.lock.lock();
                data.waitHandler.await();

                switch (data.option) {
                    case USERNAME:
                    case PASSWORD:
                        connectionManager.login(data.username, data.password);
                        data.response = Response.DONE;
                        break;
                    case CREATE_USERNAME:
                    case CREATE_PASSWORD:
                        connectionManager.create_account(data.username, data.password);
                        data.username = "";
                        data.password = "";
                        data.response = Response.DONE;
                        break;
                    case DELETE:
                        connectionManager.remove_account(data.username, data.password);
                        data.username = "";
                        data.password = "";
                        data.response = Response.DONE;
                        break;
                    case LOGOUT:
                        connectionManager.logout(data.username, data.password);
                        data.username = "";
                        data.password = "";
                        data.response = Response.DONE;
                        break;
                    case JOIN:
                        data.leaderboard = connectionManager.leaderboard();
                        data.response = Response.DONE;
                        break;
                    case PLAY:
                        connectionManager.join(data.username, data.password);
                        data.response = Response.DONE;
                        data.option = State.LEADERBOARD;

                        new Thread(() -> {
                            try {
                                String response = connectionManager.receive();
                                if (response.equals("start"))
                                    data.option = State.GAME;
                            } catch (IOException e) {
                                throw new RuntimeException(e);
                            }
                        }).start();
                        break;
                    case GAME:
                        String response = connectionManager.receive();
                        if (response == null || response.equals("defeat")) {
                            data.option = State.LOGGED_IN;
                            data.response = Response.SWITCH;
                        } else if (response.equals("winner")) {
                            data.option = State.LOGGED_IN;
                            data.response = Response.SWITCH;
                        } else if (response.equals("draw")) {
                            data.option = State.LOGGED_IN;
                            data.response = Response.SWITCH;
                        } else {
                            arena.setArena(data.username, response);
                            
                            // Verificar se a conexão está ativa antes de enviar dados
                            if (connectionManager != null) {
                                // Tratar input do teclado
                                keyboard.setKey(data.keyJogo);
                                connectionManager.Keyboard(keyboard.toString());
                                
                                // Tratar input do rato
                                mouse.setMouse(data.mouseX, data.mouseY, data.mousePressed);
                                connectionManager.mouse(mouse.toString());
                                
                                // MELHORADO: Verificar se o rato está pressionado para disparar projétil
                                if (data.mousePressed) {
                                    long currentTime = System.currentTimeMillis();
                                    if (currentTime - lastProjectileTime > PROJECTILE_COOLDOWN) {
                                        // Calcular ângulo baseado na posição do rato
                                        Player me = arena.getMe();
                                        if (me != null) {
                                            // O ângulo é calculado a partir da posição relativa do rato
                                            float mouseX = data.mouseX;
                                            float mouseY = data.mouseY;
                                            float angle = (float) Math.atan2(mouseY, mouseX);
                                            
                                            // Mostrar informação de depuração
                                            System.out.println("DEPURAÇÃO - Disparando projétil: ângulo=" + angle + 
                                                              ", posição do rato=(" + mouseX + "," + mouseY + ")");
                                            
                                            // Enviar comando de disparo com formato correto
                                            connectionManager.fireProjectile(data.username, angle, 5.0f);
                                            lastProjectileTime = currentTime;
                                        }
                                    }
                                }
                            }
                            
                            data.response = Response.DONE;
                        }
                        break;
                    case LEAVE:
                        connectionManager.send("leave:");
                        data.response = Response.DONE;
                        break;
                    case QUIT:
                        connectionManager.send("leave:");
                        connectionManager.receive();
                        data.response = Response.DONE;
                        break;
                }
                data.waitScreen.signal();
            } catch (InterruptedException | IOException e) {
                // Registar a exceção
                System.err.println("Erro no gestor: " + e.getMessage());
                e.printStackTrace();
                
                // Tentar repor o estado se possível
                try {
                    data.response = Response.ERROR;
                    data.username = "";
                    data.password = "";
                    data.waitScreen.signal();
                } catch (Exception ex) {
                    System.err.println("Falha ao repor o estado: " + ex.getMessage());
                }
            } catch (InvalidPassword | InvalidAccount | UserExists | FullServer e) {
                data.response = Response.ERROR;
                data.username = "";
                data.password = "";
                data.waitScreen.signal();
            } finally {
                data.lock.unlock();
            }
        }
    }
}