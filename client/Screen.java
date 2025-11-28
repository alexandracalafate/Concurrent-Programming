import processing.core.PApplet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Enumeração dos estados possíveis da interface de utilizador
 */
enum State {
    MENU,               // Menu principal
    LOGGED_IN,          // Utilizador autenticado
    LOGOUT,             // Processo de terminar sessão
    DELETE,             // Eliminação de conta
    USERNAME,           // Inserção de nome de utilizador
    PASSWORD,           // Inserção de palavra-passe
    CREATE_USERNAME,    // Criação de conta - nome de utilizador
    CREATE_PASSWORD,    // Criação de conta - palavra-passe
    JOIN,               // Juntar-se a uma partida
    PLAY,               // Jogar
    LEADERBOARD,        // Tabela classificativa
    GAME,               // Jogo em curso
    LEAVE,              // Sair do jogo
    QUIT,               // Sair da aplicação
    WINNER,             // Jogador vencedor
    LOSER               // Jogador derrotado
}

/**
 * Classe responsável pela interface gráfica e gestão do ecrã de jogo.
 * Implementa a lógica de desenho, controlo e interação com o utilizador.
 */
public class Screen implements Runnable {
    private PApplet applet;              // Referência ao Processing para desenhar
    private Mouse mouse;                 // Gestão de rato
    private Keyboard keyboard;           // Gestão de teclado
    private Arena arena;                 // Estado da arena de jogo
    private Data data;                   // Dados partilhados
    private int Wscreen = 800;           // Largura do ecrã
    private int Hscreen = 800;           // Altura do ecrã
    private State state = State.MENU;    // Estado atual da interface
    private long lastKeyPressedTime = 0L;// Momento da última tecla pressionada
    private long lastProjectileTime = 0L;// Momento do último projétil disparado
    private float velocityX = 0;         // Velocidade horizontal do jogador
    private float velocityY = 0;         // Velocidade vertical do jogador
    private final float acceleration = 0.5f; // Aceleração do movimento
    private final float maxSpeed = 10.0f;    // Velocidade máxima
    private final float friction = 0.05f;    // Coeficiente de atrito
    private boolean canFire = true;      // Indicador para controlar o tempo de recarga do disparo
    private final long FIRE_COOLDOWN = 200; // Tempo de recarga para disparar (milissegundos)
    private boolean debugMode = true;    // Modo de depuração para mostrar informações extras
    private String lastFireMessage = ""; // Última mensagem de disparo para depuração
    
    // Para visualização do rastro dos projéteis
    private static final int MAX_TRAIL_POINTS = 10; // Máximo de pontos do rastro
    private class TrailPoint {
        float x, y;
        long time;
        TrailPoint(float x, float y) {
            this.x = x;
            this.y = y;
            this.time = System.currentTimeMillis();
        }
    }
    private List<TrailPoint>[] projectileTrails;

    /**
     * Construtor que inicializa a interface gráfica.
     * 
     * @param applet    Referência ao Processing para desenhar
     * @param mouse     Gestão de rato
     * @param keyboard  Gestão de teclado
     * @param arena     Estado da arena de jogo
     * @param data      Dados partilhados
     */
    public Screen(PApplet applet, Mouse mouse, Keyboard keyboard, Arena arena, Data data) {
        this.applet = applet;
        this.mouse = mouse;
        this.keyboard = keyboard;
        this.arena = arena;
        this.data = data;
    }
    
    /**
     * Método principal de desenho chamado pelo Processing.
     * Desenha a interface baseada no estado atual.
     */
    public void draw() {
        // Limpa o ecrã e preenche o fundo
        applet.background(0); // Fundo preto
        
        // Desenha a interface baseada no estado atual
        switch (state) {
            case MENU:
                menuStart();
                break;
            case LOGGED_IN:
                menuLogged();
                break;
            case USERNAME:
            case PASSWORD:
                menuLogin();
                break;
            case CREATE_USERNAME:
            case CREATE_PASSWORD:
                menuCreateAcc();
                break;
            case LOGOUT:
            case DELETE:
                handleTCPState(State.MENU, State.MENU);
                break;
            case JOIN:
                handleTCPState(State.PLAY, State.LOGGED_IN);
                break;
            case PLAY:
                handleTCPState(State.LEADERBOARD, State.LOGGED_IN);
                break;
            case LEADERBOARD:
                leaderboard();
                break;
            case GAME:
                game();
                handleTCPState(State.GAME, State.LOGGED_IN);
                break;
        }
    }

    /**
     * Desenha um botão na interface.
     * 
     * @param text         Texto do botão
     * @param x            Posição X do botão
     * @param y            Posição Y do botão
     * @param buttonState  Estado para o qual mudar ao clicar
     */
    void button(String text, int x, int y, State buttonState) {
        applet.fill(240, 240, 240);
        applet.rect(x, y, Wscreen/2, Hscreen/8, 15);
        applet.fill(0, 0, 0);
        applet.text(text, x + Wscreen/4 - text.length()*4, y + Hscreen/16);
        if (applet.mousePressed && overRect(x, y, Wscreen/2, Hscreen/8)) {
            state = buttonState;
        }
    }

    /**
     * Verifica se o rato está sobre uma área retangular.
     * 
     * @param x      Posição X do retângulo
     * @param y      Posição Y do retângulo
     * @param width  Largura do retângulo
     * @param height Altura do retângulo
     * @return       Verdadeiro se o rato estiver sobre o retângulo
     */
    boolean overRect(int x, int y, int width, int height) {
        return applet.mouseX >= x && applet.mouseX <= x + width &&
                applet.mouseY >= y && applet.mouseY <= y + height;
    }

    /**
     * Processa teclas pressionadas.
     * Implementa lógica diferente para cada estado da interface.
     */
    public void keyPressed() {
        char key = applet.key;
        int keyCode = applet.keyCode;
        
        switch (state) {
            case USERNAME:
                if (key == PApplet.ENTER)
                    handleTCPState(State.LOGGED_IN, State.MENU);
                else if (key == PApplet.BACKSPACE && data.username.length() != 0)
                    data.username = data.username.substring(0, data.username.length() - 1);
                else if (key >= 'a' && key <= 'z')
                    data.username += key;
                else if (key == PApplet.TAB)
                    state = State.MENU;
                break;
            case PASSWORD:
                if (key == PApplet.ENTER)
                    handleTCPState(State.LOGGED_IN, State.MENU);
                else if (key == PApplet.BACKSPACE && data.password.length() != 0)
                    data.password = data.password.substring(0, data.password.length() - 1);
                else if (key >= 'a' && key <= 'z')
                    data.password += key;
                else if (key == PApplet.TAB)
                    state = State.MENU;
                break;
            case CREATE_USERNAME:
                if (key == PApplet.ENTER)
                    handleTCPState(State.MENU, State.MENU);
                else if (key == PApplet.BACKSPACE && data.username.length() != 0)
                    data.username = data.username.substring(0, data.username.length() - 1);
                else if (key >= 'a' && key <= 'z')
                    data.username += key;
                else if (key == PApplet.TAB)
                    state = State.MENU;
                break;
            case CREATE_PASSWORD:
                if (key == PApplet.ENTER)
                    handleTCPState(State.MENU, State.MENU);
                else if (key == PApplet.BACKSPACE && data.password.length() != 0)
                    data.password = data.password.substring(0, data.password.length() - 1);
                else if (key >= 'a' && key <= 'z')
                    data.password += key;
                else if (key == PApplet.TAB)
                    state = State.MENU;
                break;
            case LEADERBOARD:
                if (key == PApplet.TAB) {
                    state = State.LEAVE;
                    handleTCPState(State.LOGGED_IN, State.MENU);
                }
                break;
            case GAME:
                if (key == PApplet.TAB) {
                    state = State.QUIT;
                    handleTCPState(State.LOGGED_IN, State.MENU);
                }
                // Controles de movimento WASD
                if (key == 'a' || key == 'A') {
                    data.keyJogo = 'a';
                }
                if (key == 'd' || key == 'D') {
                    data.keyJogo = 'd';
                }
                if (key == 'w' || key == 'W') {
                    data.keyJogo = 'w';
                }
                if (key == 's' || key == 'S') {
                    data.keyJogo = 's';
                }
                
                // TECLA DE DISPARO: tecla 'F'
                if (key == 'f' || key == 'F') {
                    Player me = arena.getMe();
                    if (me != null && canFire) {
                        // Disparar na direção do rato
                        float mouseAngle = PApplet.atan2(applet.mouseY - Hscreen/2, applet.mouseX - Wscreen/2);
                        fireProjectile(mouseAngle);
                        canFire = false;
                        lastProjectileTime = System.currentTimeMillis();
                    }
                }
                
                // Continuar a permitir disparo com a barra de espaço
                if (key == ' ') {
                    Player me = arena.getMe();
                    if (me != null && canFire) {
                        // Disparar na direção do rato
                        float mouseAngle = PApplet.atan2(applet.mouseY - Hscreen/2, applet.mouseX - Wscreen/2);
                        fireProjectile(mouseAngle);
                        canFire = false;
                        lastProjectileTime = System.currentTimeMillis();
                    }
                }
                break;
        }
    }
    
    /**
     * Processa teclas libertadas.
     */
    public void keyReleased() {
        switch (state) {
            case GAME:
                data.keyJogo = ' '; // Tecla libertada - parar movimento
                break;
        }
    }

    /**
     * Processa comunicação com o servidor.
     * 
     * @param nextState   Estado para mudar em caso de sucesso
     * @param errorState  Estado para mudar em caso de erro
     */
    void handleTCPState(State nextState, State errorState) {
        try {
            data.lock.lock();
            data.option = state;

            data.waitHandler.signal();
            while (data.response == Response.NOTHING) data.waitScreen.await();

            if (data.response == Response.DONE) {
                state = nextState;
            }
            else if (data.response == Response.SWITCH) {
                state = data.option;
            }
            else
                state = errorState;
            data.response = Response.NOTHING;
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        } finally {
            data.lock.unlock();
        }
    }

    /**
     * Desenha a tabela classificativa.
     */
    void leaderboard() {
        applet.background(255, 255, 153);
        Set<Tuple<String, Integer>> lb = data.leaderboard;
        StringBuilder sb1 = new StringBuilder();
        StringBuilder sb2 = new StringBuilder();

        for (Tuple<String, Integer> t : lb) {
            sb1.append(t.first).append("\n\n");
            sb2.append(t.second).append("\n\n");
        }
        applet.fill(0, 0, 0);
        String title = "*** Tabela Classificativa ***";
        applet.text(title, Wscreen/2 - title.length()*3, Hscreen/16);
        applet.text(sb1.toString(), Wscreen/4, Hscreen/8);
        applet.text(sb2.toString(), 3*Wscreen/4, Hscreen/8);
        state = data.option;
    }

    /**
     * Desenha o menu inicial.
     */
    void menuStart() {
        applet.background(0, 130, 127);
        button("Entrar", Wscreen/4, Hscreen/16, State.USERNAME);
        button("Registar", Wscreen/4, Hscreen/4, State.CREATE_USERNAME);
    }

    /**
     * Desenha o menu após autenticação.
     */
    void menuLogged() {
        applet.background(0, 128, 255);
        button("Jogar", Wscreen/4, Hscreen/16, State.JOIN);
        button("Eliminar Conta", Wscreen/4, Hscreen/4, State.DELETE);
        button("Sair", Wscreen/4, Hscreen/16*3 + Hscreen/4, State.LOGOUT);
    }

    /**
     * Desenha o menu de autenticação.
     */
    void menuLogin() {
        applet.background(153, 255, 221);
        String username = "Nome de Utilizador";
        String password = "Palavra-passe";
        applet.text(username, Wscreen/2 - username.length()*4, Hscreen/32 + 4);
        applet.text(password, Wscreen/2 - username.length()*4, 7*Hscreen/32 + 4);
        button(data.username, Wscreen/4, Hscreen/16, State.USERNAME);
        button(data.password, Wscreen/4, Hscreen/4, State.PASSWORD);
    }

    /**
     * Desenha o menu de criação de conta.
     */
    void menuCreateAcc() {
        applet.background(153, 238, 255);
        String username = "Nome de Utilizador";
        String password = "Palavra-passe";
        applet.text(username, Wscreen/2 - username.length()*4, Hscreen/32 + 4);
        applet.text(password, Wscreen/2 - username.length()*4, 7*Hscreen/32 + 4);
        button(data.username, Wscreen/4, Hscreen/16, State.CREATE_USERNAME);
        button(data.password, Wscreen/4, Hscreen/4, State.CREATE_PASSWORD);
    }

    /**
     * Desenha o jogo em curso.
     * Inclui arena, jogadores, projéteis e modificadores.
     * MELHORADO: Renderização aprimorada para os projéteis e efeitos visuais.
     */
    void game() {
        // Verificar cooldown de disparo
        long currentTime = System.currentTimeMillis();
        if (!canFire && currentTime - lastProjectileTime > FIRE_COOLDOWN) {
            canFire = true;
        }
        
        // Mostrar tempo restante
        long remainingTime = arena.getRemainingTime();
        long minutes = TimeUnit.MILLISECONDS.toMinutes(remainingTime);
        long seconds = TimeUnit.MILLISECONDS.toSeconds(remainingTime) % 60;
        String timeDisplay = String.format("%02d:%02d", minutes, seconds);
        applet.fill(255);
        applet.textSize(20);
        applet.text(timeDisplay, Wscreen/2 - 30, 30);
        
        Player me = arena.getMe();
        if (me == null) return;
        
        // Desenhar fundo
        applet.background(51);
        
        // Desenhar limites da arena
        applet.stroke(255);
        applet.noFill();
        applet.rect(Wscreen/2 - arena.width/2, Hscreen/2 - arena.height/2, arena.width, arena.height);
        
        // Desenhar jogador (eu) no centro
        applet.fill(me.r, me.g, me.b);
        applet.noStroke();
        applet.circle(Wscreen/2, Hscreen/2, 30);
        
        // Desenhar indicador de direção
        applet.stroke(255);
        applet.strokeWeight(2);
        float mouseAngle = PApplet.atan2(applet.mouseY - Hscreen/2, applet.mouseX - Wscreen/2);
        applet.line(
            Wscreen/2, 
            Hscreen/2, 
            Wscreen/2 + PApplet.cos(mouseAngle) * 30, 
            Hscreen/2 + PApplet.sin(mouseAngle) * 30
        );
        
        // Desenhar outros jogadores
        for (Player p : arena.players) {
            applet.fill(p.r, p.g, p.b);
            applet.noStroke();
            applet.circle(Wscreen/2 + p.x, Hscreen/2 + p.y, 30);
            
            // Desenhar nomes dos jogadores
            applet.fill(255);
            applet.textSize(12);
            applet.text(p.username, Wscreen/2 + p.x - 20, Hscreen/2 + p.y - 25);
        }
        
        // MELHORADO: Desenhar projéteis com destaque e efeitos visuais
        for (Projectile p : arena.projectiles) {
            // Determinar cor com base no proprietário
            if (p.owner.equals(me.username)) {
                // Projéteis do jogador: cor do jogador com brilho
                applet.fill(me.r, me.g, me.b, 240);
                applet.stroke(255, 255, 255, 200);
            } else {
                // Projéteis inimigos: vermelho intenso
                applet.fill(255, 0, 0, 240);
                applet.stroke(255, 200, 200, 200);
            }
            
            // Desenhar projétil com destaque
            applet.strokeWeight(3);
            
            // Desenhar um projétil maior e mais visível
            float projectileSize = 20; // Tamanho do projétil
            applet.circle(Wscreen/2 + p.x, Hscreen/2 + p.y, projectileSize);
            
            // Desenhar rastro do projétil
            applet.noStroke();
            applet.fill(255, 255, 255, 150);
            
            // Desenhar direção do projétil (seta)
            applet.stroke(255, 255, 255, 200);
            applet.strokeWeight(2);
            float angle = PApplet.atan2(p.dy, p.dx);
            float arrowLength = 15;
            applet.line(
                Wscreen/2 + p.x, 
                Hscreen/2 + p.y,
                Wscreen/2 + p.x + PApplet.cos(angle) * arrowLength,
                Hscreen/2 + p.y + PApplet.sin(angle) * arrowLength
            );
            
            // Adicionar efeito de "aura" ao redor do projétil
            applet.noStroke();
            applet.fill(255, 255, 255, 50);
            applet.circle(Wscreen/2 + p.x, Hscreen/2 + p.y, projectileSize + 10);
            
            // Resetar estilo para próximos desenhos
            applet.noStroke();
        }
        
        // Desenhar modificadores
        for (Modifier m : arena.modifiers) {
            applet.fill(m.r, m.g, m.b);
            applet.circle(Wscreen/2 + m.x, Hscreen/2 + m.y, 20);
        }
        
        // Processar clique do rato para disparar projétil
        if (applet.mousePressed && canFire) {
            float angle = PApplet.atan2(applet.mouseY - Hscreen/2, applet.mouseX - Wscreen/2);
            fireProjectile(angle);
            canFire = false;
            lastProjectileTime = System.currentTimeMillis();
        }
        
        // Atualizar posição do rato para o servidor
        data.mouseX = applet.mouseX - Wscreen/2;
        data.mouseY = applet.mouseY - Hscreen/2;
        data.mousePressed = applet.mousePressed;
        
        // Desenhar controles e informações
        drawControls();
        
        // Mostrar informações de depuração
        if (debugMode) {
            showDebugInfo();
        }
    }
    
    /**
     * Desenha os controlos na interface.
     */
    private void drawControls() {
        applet.fill(50, 50, 50, 200);
        applet.rect(10, Hscreen - 120, 280, 110, 10);
        
        applet.fill(255);
        applet.textSize(14);
        applet.text("CONTROLOS:", 20, Hscreen - 100);
        applet.text("WASD - Movimento", 20, Hscreen - 80);
        applet.text("F ou ESPAÇO ou CLIQUE - Disparar", 20, Hscreen - 60);
        applet.text("TAB - Sair do jogo", 20, Hscreen - 40);
        
        // Botão para ativar/desativar depuração
        applet.fill(100, 100, 100);
        applet.rect(10, Hscreen - 150, 140, 25, 5);
        applet.fill(255);
        applet.textSize(12);
        applet.text("Depuração: " + (debugMode ? "ON" : "OFF"), 20, Hscreen - 132);
        
        // Verificar clique no botão de depuração
        if (applet.mousePressed && 
            applet.mouseX > 10 && applet.mouseX < 150 && 
            applet.mouseY > Hscreen - 150 && applet.mouseY < Hscreen - 125) {
            // Evitar múltiplos toggles num único clique
            if (System.currentTimeMillis() - lastKeyPressedTime > 200) {
                debugMode = !debugMode;
                lastKeyPressedTime = System.currentTimeMillis();
            }
        }
    }
    
    /**
     * Mostra informações de depuração na interface.
     */
    private void showDebugInfo() {
        Player me = arena.getMe();
        if (me == null) return;
        
        applet.fill(50, 50, 50, 200);
        applet.rect(Wscreen - 310, 10, 300, 160, 10);
        
        applet.fill(255);
        applet.textSize(12);
        applet.text("INFORMAÇÕES DE DEPURAÇÃO:", Wscreen - 300, 30);
        applet.text("Utilizador: " + me.username, Wscreen - 300, 50);
        applet.text("Posição: (" + me.x + ", " + me.y + ")", Wscreen - 300, 70);
        applet.text("Ângulo: " + me.angle, Wscreen - 300, 90);
        applet.text("Número de projéteis: " + arena.projectiles.size(), Wscreen - 300, 110);
        applet.text("Pode disparar: " + canFire, Wscreen - 300, 130);
        applet.text("Último disparo: " + lastFireMessage, Wscreen - 300, 150);
    }

    /**
     * Processa o movimento do jogador.
     * Aplica aceleração, atrito e limite de velocidade.
     */
    private void handleMovement() {
        // Calcular aceleração baseada nas teclas pressionadas
        float ax = 0, ay = 0;
        
        if (applet.keyPressed) {
            if (applet.keyCode == PApplet.UP || applet.key == 'w' || applet.key == 'W') {
                ay -= acceleration;
                data.keyJogo = 'w';
            }
            if (applet.keyCode == PApplet.DOWN || applet.key == 's' || applet.key == 'S') {
                ay += acceleration;
                data.keyJogo = 's';
            }
            if (applet.keyCode == PApplet.LEFT || applet.key == 'a' || applet.key == 'A') {
                ax -= acceleration;
                data.keyJogo = 'a';
            }
            if (applet.keyCode == PApplet.RIGHT || applet.key == 'd' || applet.key == 'D') {
                ax += acceleration;
                data.keyJogo = 'd';
            }
        } else {
            data.keyJogo = ' ';
        }
        
        // Aplicar aceleração
        velocityX += ax;
        velocityY += ay;
        
        // Aplicar atrito
        if (ax == 0) velocityX *= (1 - friction);
        if (ay == 0) velocityY *= (1 - friction);
        
        // Limitar velocidade
        float speed = PApplet.sqrt(velocityX * velocityX + velocityY * velocityY);
        if (speed > maxSpeed) {
            velocityX = (velocityX / speed) * maxSpeed;
            velocityY = (velocityY / speed) * maxSpeed;
        }
    }

    /**
     * Método para disparar projéteis.
     * MELHORADO: Comunicação aprimorada com o servidor para disparos mais confiáveis.
     * 
     * @param angle Ângulo de disparo em radianos
     */
    private void fireProjectile(float angle) {
        Player me = arena.getMe();
        if (me != null && data.connectionManager != null) {
            try {
                // Enviar comando de disparo diretamente para o servidor
                float speed = 5.0f; // Velocidade fixa para testes
                data.connectionManager.fireProjectile(me.username, angle, speed);
                
                // Atualizar mensagem de depuração
                lastFireMessage = "Ângulo: " + angle + ", Velocidade: " + speed;
                
                // Indicador visual temporário de disparo
                showFireEffect(angle);
                
            } catch (Exception e) {
                System.err.println("Erro ao disparar: " + e.getMessage());
                lastFireMessage = "ERRO: " + e.getMessage();
            }
        }
    }
    
    /**
     * Mostra um efeito visual para indicar que um disparo foi realizado.
     * 
     * @param angle Ângulo do disparo
     */
    private void showFireEffect(float angle) {
        // Criar um efeito de flash quando o jogador dispara
        applet.noStroke();
        applet.fill(255, 255, 200, 150);
        
        float x = Wscreen/2 + PApplet.cos(angle) * 40;
        float y = Hscreen/2 + PApplet.sin(angle) * 40;
        
        applet.circle(x, y, 30);
    }

    /**
     * Método principal da thread.
     * Na implementação atual, não faz nada pois o PApplet do Processing
     * já está a ser fornecido externamente.
     */
    @Override
    public void run() {
        // Não é necessário inicializar um novo PApplet, pois estamos a usar
        // o que foi fornecido pelo Processing
    }
}