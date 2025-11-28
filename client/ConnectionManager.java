import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.*;

/**
 * Classe responsável pela gestão da conexão entre o cliente e o servidor.
 * Trata de enviar e receber mensagens, e implementa métodos específicos para cada tipo de ação.
 */
public class ConnectionManager {
    // Componentes de comunicação
    private Socket socket;               // Socket para comunicação com o servidor
    private BufferedReader in;           // Leitor para receber dados do servidor
    private PrintWriter out;             // Escritor para enviar dados ao servidor
    StringBuilder sb = new StringBuilder(); // Utilizado para construir mensagens

    /**
     * Construtor que inicializa a conexão com o servidor.
     * 
     * @param host O endereço do servidor
     * @param port O número da porta de conexão
     * @throws IOException Se ocorrer um erro ao estabelecer a conexão
     */
    public ConnectionManager(String host, int port) throws IOException {
        this.socket = new Socket(host, port);
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
        this.out = new PrintWriter(socket.getOutputStream());
    }

    /**
     * Envia uma mensagem para o servidor.
     * 
     * @param message A mensagem a ser enviada
     */
    public void send(String message) {
        out.println(message);
        out.flush();
    }

    /**
     * Recebe uma mensagem do servidor.
     * 
     * @return A mensagem recebida
     * @throws IOException Se ocorrer um erro na leitura
     */
    public String receive() throws IOException {
        String message = in.readLine();
        return message;
    }

    /**
     * Realiza o login de um utilizador.
     * 
     * @param username Nome de utilizador
     * @param password Palavra-passe
     * @throws IOException Se ocorrer um erro na comunicação
     * @throws InvalidPassword Se a palavra-passe estiver incorreta
     * @throws InvalidAccount Se a conta não existir
     */
    public void login(String username, String password) throws IOException, InvalidPassword, InvalidAccount {
        sb.append("login:");
        sb.append(username);
        sb.append(" ");
        sb.append(password);
        this.send(sb.toString()); // login:username password
        sb.setLength(0);

        String response = this.receive();
        switch (response) {
            case "done":
                break;
            case "invalid_account":
                throw new InvalidAccount("Conta inválida.");
            case "invalid_password":
                throw new InvalidPassword("Palavra-passe inválida.");
        }
    }

    /**
     * Realiza o logout de um utilizador.
     * 
     * @param username Nome de utilizador
     * @param password Palavra-passe
     * @throws IOException Se ocorrer um erro na comunicação
     * @throws InvalidPassword Se a palavra-passe estiver incorreta
     * @throws InvalidAccount Se a conta não existir
     */
    public void logout(String username, String password) throws IOException, InvalidPassword, InvalidAccount {
        sb.append("logout:");
        sb.append(username);
        sb.append(" ");
        sb.append(password);
        this.send(sb.toString()); // logout:username password
        sb.setLength(0);

        String response = this.receive();
        switch (response) {
            case "done":
                break;
            case "invalid_account":
                throw new InvalidAccount("Conta inválida.");
            case "invalid_password":
                throw new InvalidPassword("Palavra-passe inválida.");
        }
    }
    
    /**
     * Junta um jogador a uma partida.
     * 
     * @param username Nome de utilizador
     * @param password Palavra-passe
     * @throws IOException Se ocorrer um erro na comunicação
     * @throws InvalidAccount Se a autenticação falhar
     * @throws FullServer Se o servidor estiver cheio
     */
    public void join(String username, String password) throws IOException, InvalidAccount, FullServer {
        sb.append("join:");
        sb.append(username);
        sb.append(" ");
        sb.append(password);
        this.send(sb.toString()); // join:username password
        sb.setLength(0);

        String response = this.receive();
        switch (response) {
            case "done":
                break;
            case "invalid_auth":
                throw new InvalidAccount("Autenticação inválida.");
            case "full_server":
                throw new FullServer("Servidor cheio.");
        }
    }

    /**
     * Cria uma nova conta.
     * 
     * @param username Nome de utilizador
     * @param password Palavra-passe
     * @throws IOException Se ocorrer um erro na comunicação
     * @throws InvalidPassword Se a palavra-passe for inválida
     * @throws UserExists Se o utilizador já existir
     */
    public void create_account(String username, String password) throws IOException, InvalidPassword, UserExists {
        sb.append("create_account:");
        sb.append(username);
        sb.append(" ");
        sb.append(password);
        this.send(sb.toString()); // create_account:username password
        sb.setLength(0);

        String response = this.receive();

        switch (response) {
            case "done":
                break;
            case "user_exists":
                throw new UserExists("Utilizador já existe.");
            case "invalid_password":
                throw new InvalidPassword("Palavra-passe inválida.");
        }
    }

    /**
     * Remove uma conta existente.
     * 
     * @param username Nome de utilizador
     * @param password Palavra-passe
     * @throws IOException Se ocorrer um erro na comunicação
     * @throws InvalidPassword Se a palavra-passe estiver incorreta
     * @throws InvalidAccount Se a conta não existir
     */
    public void remove_account(String username, String password) throws IOException, InvalidPassword, InvalidAccount {
        sb.append("remove_account:");
        sb.append(username);
        sb.append(" ");
        sb.append(password);
        this.send(sb.toString()); // remove_account:username password
        sb.setLength(0);

        String response = this.receive();
        switch (response) {
            case "done":
                break;
            case "invalid_account":
                throw new InvalidAccount("Conta inválida.");
            case "invalid_password":
                throw new InvalidPassword("Palavra-passe inválida.");
        }
    }

    /**
     * Obtém a tabela de classificação.
     * 
     * @return Um conjunto ordenado de jogadores com suas classificações
     * @throws IOException Se ocorrer um erro na comunicação
     */
    public Set<Tuple<String, Integer>> leaderboard() throws IOException {
        sb.append("leaderboard:");
        this.send(sb.toString()); // leaderboard:
        sb.setLength(0);

        String response = this.receive();
        if (response.equals("done")) response = this.receive();
        String[] playerStrings = response.split("\\|");

        // Comparador para ordenar jogadores por pontuação e então por nome
        Comparator<Tuple<String, Integer>> comp = (a1, a2) -> (!Objects.equals(a1.second, a2.second)) ? (a2.second - a1.second) : a1.first.compareTo(a2.first);
        Set<Tuple<String, Integer>> players = new TreeSet<>(comp);

        for (String playerString : playerStrings) {
            String[] playerInfo = playerString.split(" ");
            Tuple<String, Integer> newPlayer = new Tuple<>(playerInfo[0], Integer.parseInt(playerInfo[1]));
            players.add(newPlayer);
        }

        return players;
    }

    /**
     * Envia um comando para disparar um projétil.
     * MODIFICADO: Garante que o formato dos números esteja correto para o servidor Erlang.
     * 
     * @param username Nome do utilizador que dispara
     * @param angle Ângulo de disparo (em radianos)
     * @param speed Velocidade do projétil
     */
    public void fireProjectile(String username, float angle, float speed) {
        // Limpa o StringBuilder
        sb.setLength(0);
        
        // Constrói a mensagem de disparo no formato esperado pelo servidor
        sb.append("fire:");
        sb.append(username);
        sb.append(" ");
        
        // Converte para string com formatação que o servidor Erlang aceita
        // Garante no máximo 6 casas decimais para o ângulo (como esperado pelo servidor)
        sb.append(String.format(java.util.Locale.US, "%.6f", angle));
        sb.append(" ");
        // A velocidade é formatada com uma casa decimal
        sb.append(String.format(java.util.Locale.US, "%.1f", speed));
        
        // Envia a mensagem
        String message = sb.toString();
        System.out.println("DEBUG: A enviar comando de disparo: " + message);
        this.send(message);
        
        // Limpa o StringBuilder para uso futuro
        sb.setLength(0);
    }

    /**
     * Envia a posição do rato.
     * 
     * @param pos Posição do rato (coordenadas x,y)
     */
    public void mouse(Tuple<Float, Float> pos) {
        sb.append("mouse:");
        sb.append(pos.toString());
        this.send(sb.toString());
        sb.setLength(0);
    }

    /**
     * Envia a posição do rato como string.
     * 
     * @param mouse String representando a posição do rato
     */
    public void mouse(String mouse) {
        sb.append("mouse:");
        sb.append(mouse);
        this.send(sb.toString());
        sb.setLength(0);
    }

    /**
     * Envia um comando de teclado.
     * 
     * @param keyboard Tecla pressionada
     */
    public void Keyboard(String keyboard) {
        sb.append("keyboard:");
        sb.append(keyboard);
        this.send(sb.toString());
        sb.setLength(0);
    }

    /**
     * Obtém os utilizadores online.
     * 
     * @return Um conjunto de nomes de utilizadores online
     * @throws IOException Se ocorrer um erro na comunicação
     */
    public Set<String> online() throws IOException {
        sb.append("online:");
        this.send(sb.toString());
        sb.setLength(0);

        String response = this.receive();
        String[] playerStrings = response.split(" ");
        Set<String> users = new TreeSet<>();

        for (String user : playerStrings) users.add(user);

        return users;
    }
}