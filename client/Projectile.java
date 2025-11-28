/**
 * Classe que representa um projétil no jogo.
 * Contém a posição, velocidade e outras propriedades de um projétil.
 */
public class Projectile {
    public float x;        // Posição X
    public float y;        // Posição Y
    public float dx;       // Componente X da velocidade
    public float dy;       // Componente Y da velocidade
    public float speed;    // Velocidade escalar
    public String owner;   // Nome de utilizador do jogador que disparou
    public long creationTime; // Tempo de criação do projétil
    
    /**
     * Construtor para um projétil.
     * 
     * @param x Posição X inicial
     * @param y Posição Y inicial
     * @param angle Ângulo de disparo em radianos
     * @param speed Velocidade do projétil
     * @param owner Nome do jogador que disparou
     */
    public Projectile(float x, float y, float angle, float speed, String owner) {
        this.x = x;
        this.y = y;
        this.speed = speed;
        this.owner = owner;
        
        // Calcular componentes da velocidade baseados no ângulo
        this.dx = (float)Math.cos(angle) * speed;
        this.dy = (float)Math.sin(angle) * speed;
        
        // Registar momento de criação
        this.creationTime = System.currentTimeMillis();
        
        // Imprimir dados do projétil para depuração
        System.out.println("Projétil criado: x=" + x + ", y=" + y + 
                           ", angle=" + angle + ", speed=" + speed + 
                           ", dx=" + dx + ", dy=" + dy + ", owner=" + owner);
    }
    
    /**
     * Atualiza a posição do projétil baseado na sua velocidade.
     * Este método é chamado a cada frame para mover o projétil.
     */
    public void update() {
        x += dx;
        y += dy;
    }
    
    /**
     * Verifica se o projétil ainda está dentro do tempo de vida.
     * Os projéteis têm um tempo de vida limitado para evitar que fiquem
     * permanentemente no jogo.
     * 
     * @param maxLifetime Tempo máximo de vida em milissegundos
     * @return Verdadeiro se o projétil ainda estiver ativo
     */
    public boolean isAlive(long maxLifetime) {
        return (System.currentTimeMillis() - creationTime) < maxLifetime;
    }
    
    /**
     * Calcula a distância até um ponto.
     * Útil para deteção de colisões.
     * 
     * @param px Coordenada X do ponto
     * @param py Coordenada Y do ponto
     * @return A distância até o ponto
     */
    public float distanceTo(float px, float py) {
        float dx = this.x - px;
        float dy = this.y - py;
        return (float)Math.sqrt(dx*dx + dy*dy);
    }
    
    /**
     * Verifica se o projétil colide com um círculo.
     * Útil para deteção de colisões com jogadores e modificadores.
     * 
     * @param cx Coordenada X do centro do círculo
     * @param cy Coordenada Y do centro do círculo
     * @param radius Raio do círculo
     * @return Verdadeiro se há colisão
     */
    public boolean collidesWith(float cx, float cy, float radius) {
        // O raio do projétil é fixo como 5 unidades
        float projectileRadius = 5.0f;
        float distance = distanceTo(cx, cy);
        return distance < (radius + projectileRadius);
    }
    
    /**
     * Verifica se o projétil está dentro dos limites da arena.
     * 
     * @param arenaWidth Largura da arena
     * @param arenaHeight Altura da arena
     * @return Verdadeiro se o projétil está dentro dos limites
     */
    public boolean isInsideArena(float arenaWidth, float arenaHeight) {
        float halfWidth = arenaWidth / 2;
        float halfHeight = arenaHeight / 2;
        
        return (x >= -halfWidth && x <= halfWidth && 
                y >= -halfHeight && y <= halfHeight);
    }
    
    /**
     * Representação em texto do projétil.
     * Útil para depuração.
     */
    @Override
    public String toString() {
        return "Projétil[x=" + x + ", y=" + y + ", dx=" + dx + ", dy=" + dy + 
               ", velocidade=" + speed + ", dono=" + owner + "]";
    }
}