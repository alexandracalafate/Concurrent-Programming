import java.util.ArrayList;
import java.util.List;

/**
 * Classe que representa a arena de jogo.
 * Gere os jogadores, projéteis, modificadores e o estado geral do jogo.
 */
public class Arena {
    public Player me;                                // Jogador atual (eu)
    public List<Player> players = new ArrayList<>(); // Lista de jogadores adversários
    public List<Projectile> projectiles = new ArrayList<>(); // Lista de projéteis ativos
    public List<Modifier> modifiers = new ArrayList<>();     // Lista de modificadores
    public long matchStartTime = 0;                  // Hora de início da partida
    public static final long MATCH_DURATION = 120000; // 2 minutos em milissegundos
    public int width = 800;  // Largura da arena
    public int height = 800; // Altura da arena
    private boolean debug = true; // Modo depuração para imprimir informações

    /**
     * Obtém o jogador atual.
     * 
     * @return O jogador atual (eu)
     */
    public synchronized Player getMe() {
        return this.me;
    }

    /**
     * Define o estado da arena com jogadores.
     * 
     * @param p  O jogador atual
     * @param lp Lista de jogadores adversários
     */
    public synchronized void setArena(Player p, List<Player> lp) {
        this.me = p;
        this.players = lp;
    }

    /**
     * Define o estado da arena a partir da resposta do servidor.
     * Esta função processa a string de resposta e atualiza o estado da arena.
     * MELHORADO: Processamento aprimorado dos projéteis e tratamento de erros.
     * 
     * @param username Nome de utilizador do jogador atual
     * @param response Resposta do servidor contendo os dados da arena
     */
    public synchronized void setArena(String username, String response) {
        // Limpar as listas existentes
        this.players.clear();
        this.projectiles.clear();
        this.modifiers.clear();
        
        // Imprimir a resposta para depuração
        if (debug) {
            System.out.println("DEPURAÇÃO - Resposta do servidor: " + response);
        }
        
        // Dividir a resposta em secções
        String[] sections = response.split("\\|");
        
        // Processar jogadores
        if (sections.length > 0 && !sections[0].isEmpty()) {
            String[] playerStrings = sections[0].split("\\$");
            for (String playerString : playerStrings) {
                if (playerString.isEmpty()) continue;
                
                String[] playerInfo = playerString.split(" ");
                if (playerInfo.length >= 7) { // Verificar se temos informações suficientes
                    try {
                        Player player = new Player(
                            playerInfo[0],                  // username
                            playerInfo[1],                  // color
                            Float.parseFloat(playerInfo[2]), // x
                            Float.parseFloat(playerInfo[3]), // y
                            Float.parseFloat(playerInfo[4]), // angle
                            Integer.parseInt(playerInfo[5]), // wins
                            Integer.parseInt(playerInfo[6])  // level
                        );
                        
                        if (player.username.equals(username))
                            this.me = player;
                        else
                            this.players.add(player);
                    } catch (NumberFormatException e) {
                        if (debug) {
                            System.out.println("DEPURAÇÃO - Erro ao processar jogador: " + e.getMessage());
                        }
                    }
                } else {
                    if (debug) {
                        System.out.println("DEPURAÇÃO - Informações de jogador incompletas: " + playerString);
                    }
                }
            }
        }
        
        // Processar projéteis
        if (sections.length > 1) {
            String[] projectileStrings = sections[1].split("\\$");
            if (debug) {
                System.out.println("DEPURAÇÃO - Secção de projéteis: " + sections[1]);
                System.out.println("DEPURAÇÃO - Número de strings de projéteis: " + projectileStrings.length);
            }
            
            for (String projectileString : projectileStrings) {
                if (projectileString.isEmpty()) continue;
                
                if (debug) {
                    System.out.println("DEPURAÇÃO - A processar projétil: " + projectileString);
                }
                
                String[] projectileInfo = projectileString.split(" ");
                if (projectileInfo.length >= 5) { // Verificar se temos informações suficientes
                    try {
                        float projX = Float.parseFloat(projectileInfo[0]);
                        float projY = Float.parseFloat(projectileInfo[1]);
                        float angle = Float.parseFloat(projectileInfo[2]);
                        float speed = Float.parseFloat(projectileInfo[3]);
                        String owner = projectileInfo[4];
                        
                        Projectile projectile = new Projectile(projX, projY, angle, speed, owner);
                        this.projectiles.add(projectile);
                        
                        if (debug) {
                            System.out.println("DEPURAÇÃO - Adicionado projétil: x=" + projX + ", y=" + projY + 
                                              ", angle=" + angle + ", speed=" + speed + ", owner=" + owner);
                        }
                    } catch (NumberFormatException e) {
                        System.err.println("Erro ao processar projétil: " + e.getMessage());
                        if (debug) {
                            System.out.println("DEPURAÇÃO - Erro ao processar projétil: " + projectileString);
                            e.printStackTrace();
                        }
                    }
                } else {
                    if (debug) {
                        System.out.println("DEPURAÇÃO - Informações de projétil incompletas: " + projectileString);
                    }
                }
            }
        }
        
        // Processar modificadores
        if (sections.length > 2) {
            String[] modifierStrings = sections[2].split("\\$");
            for (String modifierString : modifierStrings) {
                if (modifierString.isEmpty()) continue;
                String[] modifierInfo = modifierString.split(" ");
                if (modifierInfo.length >= 3) { // Verificar se temos informações suficientes
                    try {
                        Modifier modifier = new Modifier(
                            Float.parseFloat(modifierInfo[0]),
                            Float.parseFloat(modifierInfo[1]),
                            modifierInfo[2]
                        );
                        this.modifiers.add(modifier);
                    } catch (NumberFormatException e) {
                        System.err.println("Erro ao processar modificador: " + e.getMessage());
                        if (debug) {
                            System.out.println("DEPURAÇÃO - Erro ao processar modificador: " + modifierString);
                            e.printStackTrace();
                        }
                    }
                }
            }
        }
        
        // Processar tempo da partida, se disponível
        if (sections.length > 3) {
            try {
                this.matchStartTime = Long.parseLong(sections[3]);
            } catch (NumberFormatException e) {
                System.err.println("Erro ao processar tempo da partida: " + e.getMessage());
                if (debug) {
                    System.out.println("DEPURAÇÃO - Erro ao processar tempo da partida: " + sections[3]);
                    e.printStackTrace();
                }
            }
        }
        
        if (debug) {
            System.out.println("DEPURAÇÃO - Número de jogadores: " + (this.players.size() + (this.me != null ? 1 : 0)));
            System.out.println("DEPURAÇÃO - Número de projéteis: " + this.projectiles.size());
            System.out.println("DEPURAÇÃO - Número de modificadores: " + this.modifiers.size());
        }
        
        // Ajustar coordenadas para serem relativas ao jogador
        if (me != null) {
            for (Player p : this.players) {
                p.x -= me.x;
                p.y -= me.y;
            }
            
            for (Projectile p : this.projectiles) {
                p.x -= me.x;
                p.y -= me.y;
            }
            
            for (Modifier m : this.modifiers) {
                m.x -= me.x;
                m.y -= me.y;
            }
            
            me.x = 0;
            me.y = 0;
        }
    }

    /**
     * Obtém o estado atual da arena.
     * 
     * @return Um par contendo o jogador atual e a lista de adversários
     */
    public synchronized Tuple<Player, List<Player>> getArena() {
        return new Tuple<>(this.me, this.players);
    }
    
    /**
     * Calcula o tempo restante da partida.
     * 
     * @return Tempo restante em milissegundos
     */
    public synchronized long getRemainingTime() {
        if (matchStartTime == 0) return MATCH_DURATION;
        long elapsedTime = System.currentTimeMillis() - matchStartTime;
        long remainingTime = MATCH_DURATION - elapsedTime;
        return Math.max(0, remainingTime);
    }
}