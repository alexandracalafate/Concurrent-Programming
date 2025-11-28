-module(server).
-import(files, [readAccounts/0, writeAccounts/1]).
-import(accounts, [createAccount/4, removeAccount/4, login/4, logout/4, auth/3]).
-import(geometry, [insideCircle/2, dist/2]).
-import(math, [sin/1, cos/1, sqrt/1]).
-export([start/1, start/0, parseGame/2]).

%% -----------------------------------
%% Registos para as estruturas do jogo
%% -----------------------------------

-record(player, {
    username,           %% Nome do utilizador
    pid,                %% Identificador do processo
    color,              %% Cor do jogador
    pos = {0, 0},       %% Posição (x, y)
    angle = 0.0,        %% Ângulo de orientação
    speed = 0.0,        %% Velocidade atual
    level = 1,          %% Nível do jogador
    score = 0,          %% Pontuação
    consecutive_wins = 0,    %% Vitórias consecutivas
    consecutive_losses = 0,  %% Derrotas consecutivas
    last_projectile_time = 0, %% Momento do último disparo
    projectile_speed = 5.0,   %% Velocidade base dos projéteis
    projectile_cooldown = 500 %% Tempo de recarga base em milissegundos
}).

-record(projectile, {
    pos = {0, 0},       %% Posição (x, y)
    dir = {0, 0},       %% Direção (dx, dy)
    speed = 5.0,        %% Velocidade
    owner               %% Nome do utilizador proprietário
}).

-record(modifier, {
    pos = {0, 0},       %% Posição (x, y)
    type                %% Tipo: green, red, blue, orange
}).

-record(game_state, {
    players = [],       %% Lista de jogadores
    projectiles = [],   %% Lista de projéteis
    modifiers = [],     %% Lista de modificadores
    start_time,         %% Tempo de início da partida
    map_width = 800,    %% Largura do mapa
    map_height = 800    %% Altura do mapa
}).

%% -----------------------------------
%% Servidor começa aqui
%% -----------------------------------

start(Port) -> register(?MODULE, spawn(fun()-> server(Port) end)).
start() -> register(?MODULE, spawn(fun()-> server(8000) end)).

%% No início da função server
server(Port) ->
    io:format("A iniciar servidor na porta ~p~n", [Port]),
    ResTCP = gen_tcp:listen(Port, [binary, {packet, line}, {reuseaddr, true}]),
    io:format("Resultado da operação listen: ~p~n", [ResTCP]),
    case ResTCP of
        {error, Reason} -> 
            io:format("ERRO: Não foi possível criar o socket. Motivo: ~p~n", [Reason]),
            Reason;
        {ok, LSock} ->
            io:format("Servidor inicializado com sucesso! Socket: ~p~n", [LSock]),
            AcceptorPid = spawn(fun() -> acceptor(LSock) end),
            io:format("Acceptor iniciado: ~p~n", [AcceptorPid]),
            Party = spawn(fun() -> party([]) end),
            io:format("Party iniciada: ~p~n", [Party]),
            serverLoop(files:readAccounts(), Party, 0, [])
    end.

%% Users -> Mapa de utilizadores: username -> {password, score, loggedIn, level, consecutiveWins, consecutiveLosses}
%% Party -> Pid da partida atual
%% Ongoing -> Número de jogos em curso
%% ActiveGames -> Lista de PIDs de jogos ativos
serverLoop(Users, Party, Ongoing, ActiveGames) ->
    receive
        {create_account, User, Password, From} ->
            NewUsers = accounts:createAccount(Users, User, Password, From),
            serverLoop(NewUsers, Party, Ongoing, ActiveGames);
        {remove_account, User, Password, From} ->
            NewUsers = accounts:removeAccount(Users, User, Password, From),
            serverLoop(NewUsers, Party, Ongoing, ActiveGames);
        {login, User, Password, From} ->
            NewUsers = accounts:login(Users, User, Password, From),
            serverLoop(NewUsers, Party, Ongoing, ActiveGames);
        {logout, User, Password, From} ->
            NewUsers = accounts:logout(Users, User, Password, From),
            serverLoop(NewUsers, Party, Ongoing, ActiveGames);
        {join, User, Password, From} ->
            Auth = accounts:auth(Users, User, Password),
            case maps:find(User, Users) of
                {ok, {_Password, _Score, _LoggedIn, Level, ConsWins, ConsLosses}} ->
                    if
                        Ongoing >= 10 ->
                            From ! full_server,
                            serverLoop(Users, Party, Ongoing, ActiveGames);
                        Auth ->
                            Party ! {join, User, From, Level, ConsWins, ConsLosses},
                            serverLoop(Users, Party, Ongoing, ActiveGames);
                        true ->
                            From ! invalid_auth,
                            serverLoop(Users, Party, Ongoing, ActiveGames)
                    end;
                _ ->
                    From ! invalid_auth,
                    serverLoop(Users, Party, Ongoing, ActiveGames)
            end;
        {start, GamePid, _} ->
            NewParty = spawn(fun() -> party([]) end),
            serverLoop(Users, NewParty, Ongoing + 1, [GamePid | ActiveGames]);
        {online, From} ->
            From ! [Username || {Username, {_Password, _Score, LoggedIn, _Level, _ConsWins, _ConsLosses}} <- maps:to_list(Users), LoggedIn],
            serverLoop(Users, Party, Ongoing, ActiveGames);
        {leaderboard, From} ->
            %% Lista ordenada por nível e depois por vitórias consecutivas
            UserList = [{Username, Level, ConsWins} || 
                       {Username, {_Password, _Score, _LoggedIn, Level, ConsWins, _ConsLosses}} <- maps:to_list(Users)],
            
            %% Ordenar por nível (decrescente) e depois por vitórias consecutivas (decrescente)
            SortedList = lists:sort(
                fun({_U1, L1, W1}, {_U2, L2, W2}) -> 
                    if L1 > L2 -> true;
                       L1 < L2 -> false;
                       true -> W1 >= W2
                    end
                end, 
                UserList),
            
            %% Pegar apenas top 10
            Top10 = lists:sublist(SortedList, 10),
            
            %% Formatar para enviar: username level
            FormattedList = [{Username, Level} || {Username, Level, _Wins} <- Top10],
            
            From ! FormattedList,
            serverLoop(Users, Party, Ongoing, ActiveGames);

{gameover, Winner, Loser, GamePid} ->
            io:format("Fim de Jogo. Vencedor: ~p, Perdedor: ~p~n", [Winner, Loser]),
            
            %% Atualizar estatísticas do vencedor
            case maps:find(Winner, Users) of
                {ok, {WPass, WScore, WLoggedIn, WLevel, WConsWins, _}} ->
                    %% Incrementar vitórias consecutivas
                    NewWConsWins = WConsWins + 1,
                    %% Verificar se sobe de nível
                    NewWLevel = if 
                        NewWConsWins >= WLevel -> WLevel + 1;
                        true -> WLevel
                    end,
                    
                    %% Atualizar vencedor no mapa de utilizadores
                    NewUsers1 = maps:update(
                        Winner, 
                        {WPass, WScore + 1, WLoggedIn, NewWLevel, NewWConsWins, 0}, 
                        Users),
                    
                    %% Atualizar estatísticas do perdedor
                    case maps:find(Loser, NewUsers1) of
                        {ok, {LPass, LScore, LLoggedIn, LLevel, _, LConsLosses}} ->
                            %% Incrementar derrotas consecutivas
                            NewLConsLosses = LConsLosses + 1,
                            %% Verificar se desce de nível
                            LossesToDecrease = ceiling(LLevel / 2),
                            NewLLevel = if
                                NewLConsLosses >= LossesToDecrease, LLevel > 1 -> LLevel - 1;
                                true -> LLevel
                            end,
                            
                            %% Atualizar perdedor no mapa de utilizadores
                            NewUsers2 = maps:update(
                                Loser, 
                                {LPass, LScore, LLoggedIn, NewLLevel, 0, NewLConsLosses}, 
                                NewUsers1),
                            
                            files:writeAccounts(NewUsers2),
                            GamePid ! winner,
                            serverLoop(NewUsers2, Party, Ongoing - 1, lists:delete(GamePid, ActiveGames));
                        _ ->
                            files:writeAccounts(NewUsers1),
                            GamePid ! winner,
                            serverLoop(NewUsers1, Party, Ongoing - 1, lists:delete(GamePid, ActiveGames))
                    end;
                _ ->
                    GamePid ! winner,
                    serverLoop(Users, Party, Ongoing - 1, lists:delete(GamePid, ActiveGames))
            end;
        {game_draw, Player1, Player2, GamePid} ->
            io:format("Empate entre: ~p e ~p~n", [Player1, Player2]),
            GamePid ! draw,
            serverLoop(Users, Party, Ongoing - 1, lists:delete(GamePid, ActiveGames));
        {game_ended, GamePid} ->
            serverLoop(Users, Party, Ongoing - 1, lists:delete(GamePid, ActiveGames))
    end.

%% Cálculo do teto (ceiling) para divisão
ceiling(X) ->
    T = trunc(X),
    case X - T of
        0 -> T;
        _ -> T + 1
    end.

%% -----------------------------------
%% Sistema de partidas
%% -----------------------------------

%% Fila de espera para jogadores
party(Queue) ->
    receive
        {join, User, From, Level, ConsWins, ConsLosses} ->
            From ! {done, self()},
            %% Adicionar jogador à fila com seu nível
            NewPlayer = {User, From, Level, ConsWins, ConsLosses},
            NewQueue = Queue ++ [NewPlayer],
            
            %% Tentar encontrar um par com diferença de nível <= 1
            case find_match(NewPlayer, NewQueue -- [NewPlayer]) of
                {match, MatchedPlayer} ->
                    {MatchUser, MatchFrom, MatchLevel, MatchConsWins, MatchConsLosses} = MatchedPlayer,
                    %% Iniciar uma partida com estes jogadores
                    GamePid = spawn(fun() -> 
                        game([{User, From, Level, ConsWins, ConsLosses}, 
                            {MatchUser, MatchFrom, MatchLevel, MatchConsWins, MatchConsLosses}]) 
                    end),
                    ?MODULE ! {start, GamePid, self()},
                    MatchFrom ! {start, GamePid}, 
                    From ! {start, GamePid},
                    %% Remover jogadores pareados da fila
                    RemainingQueue = NewQueue -- [NewPlayer, MatchedPlayer],
                    party(RemainingQueue);
                no_match ->
                    party(NewQueue)
            end;
            
        {leave, User, From} ->
            From ! leave_done,
            NewQueue = [{U, P, L, W, Ls} || {U, P, L, W, Ls} <- Queue, U /= User],
            party(NewQueue)
    end.

%% Encontrar um jogador com diferença de nível <= 1
find_match({_, _, Level, _, _}, Queue) ->
    MatchedPlayers = [{U, P, L, W, Ls} || {U, P, L, W, Ls} <- Queue, abs(L - Level) =< 1],
    case MatchedPlayers of
        [] -> no_match;
        [Match | _] -> {match, Match}
    end.

%% -----------------------------------
%% Lógica do jogo
%% -----------------------------------

game(Players) ->
    io:format("A iniciar jogo com jogadores: ~p~n", [Players]),
    
    %% Inicializar estado do jogo
    GameState = init_game(Players),
    
    %% Iniciar temporizador do jogo - 2 minutos
    self() ! start_timer,
    
    %% Iniciar ciclo do jogo
    game_loop(GameState, os:timestamp()).

init_game(Players) ->
    %% Configurar posições iniciais dos jogadores em lados opostos
    {Player1, Player2} = setup_player_positions(Players),
    
    %% Inicializar registo do jogo
    #game_state{
        players = [Player1, Player2],
        projectiles = [],
        modifiers = [],
        start_time = os:timestamp(),
        map_width = 800,
        map_height = 800
    }.

setup_player_positions([{User1, From1, Level1, ConsWins1, ConsLosses1}, 
                       {User2, From2, Level2, ConsWins2, ConsLosses2}]) ->
    %% Escolher cores aleatórias
    Color1 = choose_color(),
    Color2 = choose_color(),
    
    %% Posicionar jogadores em lados opostos
    Player1 = #player{
        username = User1,
        pid = From1,
        color = Color1,
        pos = {100, 400},  %% Lado esquerdo
        level = Level1,
        consecutive_wins = ConsWins1,
        consecutive_losses = ConsLosses1
    },
    
    Player2 = #player{
        username = User2,
        pid = From2,
        color = Color2,
        pos = {700, 400},  %% Lado direito
        level = Level2,
        consecutive_wins = ConsWins2,
        consecutive_losses = ConsLosses2
    },
    
    {Player1, Player2}.

choose_color() ->
    case rand:uniform(3) of
        1 -> red;
        2 -> green;
        3 -> blue
    end.

game_loop(GameState, LastTick) ->
    receive
        start_timer ->
            %% Agendar fim do jogo após 2 minutos
            timer:send_after(120000, game_over),
            %% Agendar o primeiro tick
            self() ! tick,
            game_loop(GameState, LastTick);
            
        tick ->
            %% Calcular delta time
            Now = os:timestamp(),
            DeltaTime = timer:now_diff(Now, LastTick) / 1000000,  %% em segundos
            
            %% Atualizar estado do jogo
            NewGameState = update_game_state(GameState, DeltaTime),
            
            %% Enviar estado do jogo para os jogadores
            send_game_state(NewGameState),
            
            %% Agendar próximo tick (mirar em 60fps)
            timer:send_after(16, tick),  %% ~60fps
            
            game_loop(NewGameState, Now);
            
        {keyboard, Username, Key, _From} ->
            %% Processar input do teclado
            NewGameState = handle_keyboard_input(GameState, Username, Key),
            game_loop(NewGameState, LastTick);
            
        {mouse, Username, MousePos, _From} ->
            %% Processar posição do rato
            NewGameState = handle_mouse_position(GameState, Username, MousePos),
            game_loop(NewGameState, LastTick);
            
        {fire, Username, Angle, Speed, _From} ->
            %% Processar disparo de projétil
            NewGameState = handle_fire(GameState, Username, Angle, Speed),
            game_loop(NewGameState, LastTick);
            
        {leave, Username, From} ->
            %% Processar saída de jogador
            From ! leave_done,
            %% Encontrar o outro jogador
            OtherPlayers = [P || P <- GameState#game_state.players, P#player.username /= Username],
            case OtherPlayers of
                [OtherPlayer | _] ->
                    %% Declarar o outro jogador como vencedor
                    ?MODULE ! {gameover, OtherPlayer#player.username, Username, self()};
                [] ->
                    %% Caso não haja outro jogador, apenas encerrar o jogo
                    ?MODULE ! {game_ended, self()}
            end,
            exit(normal);
            
        game_over ->
            %% Jogo encerrado por tempo
            handle_game_over(GameState);
            
        winner ->
            %% Confirmação de vitória recebida do servidor
            exit(normal);
            
        draw ->
            %% Confirmação de empate recebida do servidor
            exit(normal);
            
        _ ->
            %% Ignorar outras mensagens
            game_loop(GameState, LastTick)
    end.

update_game_state(GameState, DeltaTime) ->
    %% Atualizar posições de todas as entidades
    UpdatedPlayers = update_players(GameState#game_state.players, GameState, DeltaTime),
    UpdatedProjectiles = update_projectiles(GameState#game_state.projectiles, DeltaTime),
    
    %% Gerar novos modificadores aleatoriamente
    UpdatedModifiers = maybe_spawn_modifier(GameState#game_state.modifiers),
    
    %% Verificar colisões
    {FinalPlayers, FinalProjectiles, FinalModifiers} = 
        handle_collisions(UpdatedPlayers, UpdatedProjectiles, UpdatedModifiers, GameState),
    
    %% Retornar estado de jogo atualizado
    GameState#game_state{
        players = FinalPlayers,
        projectiles = FinalProjectiles,
        modifiers = FinalModifiers
    }.

update_players(Players, GameState, DeltaTime) ->
    [update_player(P, GameState, DeltaTime) || P <- Players].

update_player(Player, GameState, DeltaTime) ->
    %% Calcular nova posição baseada na velocidade e direção atual
    {X, Y} = Player#player.pos,
    Angle = Player#player.angle,
    Speed = Player#player.speed,
    
    %% Calcular componentes da velocidade
    Vx = math:cos(Angle) * Speed,
    Vy = math:sin(Angle) * Speed,
    
    %% Calcular nova posição
    NewX = X + Vx * DeltaTime,
    NewY = Y + Vy * DeltaTime,
    
    %% Verificar limites do mapa
    {FinalX, FinalY, NewScore} = check_boundaries(
        {NewX, NewY}, 
        GameState#game_state.map_width, 
        GameState#game_state.map_height,
        Player#player.score
    ),
    
    %% Aplicar desaceleração natural
    NewSpeed = max(0, Speed - 0.1 * DeltaTime),
    
    %% Gradualmente restaurar estatísticas de projéteis para o padrão
    NewProjectileSpeed = 5.0 + (Player#player.projectile_speed - 5.0) * 0.99,
    NewProjectileCooldown = 500 + (Player#player.projectile_cooldown - 500) * 0.99,
    
    %% Retornar jogador atualizado
    Player#player{
        pos = {FinalX, FinalY},
        speed = NewSpeed,
        score = NewScore,
        projectile_speed = NewProjectileSpeed,
        projectile_cooldown = NewProjectileCooldown
    }.

check_boundaries({X, Y}, Width, Height, Score) ->
    HalfWidth = Width / 2,
    HalfHeight = Height / 2,
    
    %% Verificar se o jogador atingiu os limites e ajustar posição
    {NewX, NewY, BoundaryHit} = 
        if
            X < -HalfWidth -> {-HalfWidth, Y, true};
            X > HalfWidth -> {HalfWidth, Y, true};
            Y < -HalfHeight -> {X, -HalfHeight, true};
            Y > HalfHeight -> {X, HalfHeight, true};
            true -> {X, Y, false}
        end,
    
    %% Se o limite foi atingido, adicionar penalidade de pontuação
    NewScore = if 
        BoundaryHit -> Score - 2;  %% Penalidade por atingir o limite
        true -> Score
    end,
    
    {NewX, NewY, NewScore}.

%% Atualizar posições dos projéteis
update_projectiles(Projectiles, DeltaTime) ->
    %% Atualizar posição de cada projétil
    [update_projectile(P, DeltaTime) || P <- Projectiles].

update_projectile(Projectile, DeltaTime) ->
    %% Calcular nova posição baseada na direção e velocidade
    {X, Y} = Projectile#projectile.pos,
    {Dx, Dy} = Projectile#projectile.dir,
    Speed = Projectile#projectile.speed,
    
    %% Garantir que todos os valores são floats
    X1 = ensure_float(X),
    Y1 = ensure_float(Y),
    Dx1 = ensure_float(Dx),
    Dy1 = ensure_float(Dy),
    Speed1 = ensure_float(Speed),
    
    %% Calcular nova posição
    NewX = X1 + Dx1 * Speed1 * DeltaTime,
    NewY = Y1 + Dy1 * Speed1 * DeltaTime,
    
    %% Retornar projétil atualizado
    Projectile#projectile{pos = {NewX, NewY}}.

%% Função para verificar se uma coordenada está dentro dos limites do mapa
is_inside_boundaries(X, Y, HalfWidth, HalfHeight) ->
    (X >= -HalfWidth) andalso (X =< HalfWidth) andalso
    (Y >= -HalfHeight) andalso (Y =< HalfHeight).

%% Função para possivelmente gerar um modificador
maybe_spawn_modifier(Modifiers) ->
    %% Limitar o número de modificadores
    MaxModifiers = 8,  %% máximo de 8 modificadores (2 de cada tipo)
    
    %% Aleatoriamente gerar um novo modificador
    SpawnChance = 0.05,  %% 5% de chance por frame
    
    if 
        length(Modifiers) < MaxModifiers ->
            RandomValue = rand:uniform(),
            if
                RandomValue < SpawnChance ->
                    %% Escolher posição aleatória
                    X = rand:uniform(700) - 350,
                    Y = rand:uniform(700) - 350,
                    
                    %% Escolher tipo de modificador
                    Type = case rand:uniform(4) of
                        1 -> green;
                        2 -> red;
                        3 -> blue;
                        4 -> orange
                    end,
                    
                    %% Adicionar novo modificador
                    [#modifier{pos = {X, Y}, type = Type} | Modifiers];
                true ->
                    Modifiers
            end;
        true ->
            Modifiers
    end.

handle_projectile_boundary_collisions(Projectiles, GameState) ->
    %% Remover projéteis que atingiram os limites
    Width = GameState#game_state.map_width,
    Height = GameState#game_state.map_height,
    HalfWidth = Width / 2,
    HalfHeight = Height / 2,
    
    [P || P <- Projectiles, is_inside_boundaries(element(1, P#projectile.pos), element(2, P#projectile.pos), HalfWidth, HalfHeight)].

handle_collisions(Players, Projectiles, Modifiers, GameState) ->
    %% Verificar colisões entre jogador e projétil
    {Players1, Projectiles1} = handle_player_projectile_collisions(Players, Projectiles),
    
    %% Verificar colisões entre projétil e limites do mapa
    Projectiles2 = handle_projectile_boundary_collisions(Projectiles1, GameState),
    
    %% Verificar colisões entre jogador e modificador
    {Players2, Modifiers1} = handle_player_modifier_collisions(Players1, Modifiers),
    
    %% Retornar entidades atualizadas
    {Players2, Projectiles2, Modifiers1}.

handle_player_projectile_collisions(Players, Projectiles) ->
    %% Verificar cada jogador contra cada projétil
    FoldFun = fun(Projectile, {Ps, AccProjs}) ->
        %% Verificar se o projétil atingiu algum jogador
        case check_projectile_hit(Projectile, Ps) of
            {hit, _HitPlayer, NewPlayers} ->  %% Usando _ para indicar variável não utilizada
                %% Projétil atingiu um jogador
                {NewPlayers, AccProjs};
            no_hit ->
                %% Projétil não atingiu nenhum jogador
                {Ps, [Projectile | AccProjs]}
        end
    end,
    
    lists:foldl(FoldFun, {Players, []}, Projectiles).


check_projectile_hit(Projectile, Players) ->
    %% Não atingir projéteis próprios
    Owner = Projectile#projectile.owner,
    
    %% Verificar colisão com cada jogador
    lists:foldl(
        fun(Player, Acc) ->
            %% Pular projéteis do próprio jogador
            if 
                Player#player.username =:= Owner ->
                    Acc;
                true ->
                    %% Verificar colisão
                    ProjectilePos = Projectile#projectile.pos,
                    PlayerPos = Player#player.pos,
                    
                    %% Raio do jogador = 15, Raio do projétil = 5
                    Distance = geometry:dist(ProjectilePos, PlayerPos),
                    
                    if 
                        Distance < 20 ->  %% 15 + 5
                            %% Acertou - atualizar pontuação do jogador
                            OwnerPlayer = find_player(Owner, Players),
                            NewOwnerPlayer = OwnerPlayer#player{score = OwnerPlayer#player.score + 1},
                            
                            %% Atualizar lista de jogadores
                            NewPlayers = replace_player(NewOwnerPlayer, Players),
                            
                            {hit, Player, NewPlayers};
                        true ->
                            Acc
                    end
            end
        end,
        no_hit,
        Players
    ).

find_player(Username, Players) ->
    [Player] = [P || P <- Players, P#player.username =:= Username],
    Player.

replace_player(Player, Players) ->
    [P || P <- Players, P#player.username =/= Player#player.username] ++ [Player].

handle_player_modifier_collisions(Players, Modifiers) ->
    %% Verificar cada jogador contra cada modificador
    FoldFun = fun(Player, {AccPlayers, Mods}) ->
        %% Verificar se o jogador atingiu algum modificador
        case check_modifier_hit(Player, Mods) of
            {hit, _HitModifier, NewPlayer, RemainingMods} -> %% Usando _ para variável não utilizada
                %% Jogador atingiu um modificador
                {[NewPlayer | [P || P <- AccPlayers, P#player.username =/= Player#player.username]], 
                RemainingMods};
            no_hit ->
                %% Jogador não atingiu nenhum modificador
                {[Player | AccPlayers], Mods}
        end
    end,
    
    {ReversedPlayers, FinalMods} = lists:foldl(FoldFun, {[], Modifiers}, Players),
    {lists:reverse(ReversedPlayers), FinalMods}.


check_modifier_hit(Player, Modifiers) ->
    %% Verificar colisão com cada modificador
    lists:foldl(
        fun(Modifier, Acc) ->
            %% Verificar colisão
            ModifierPos = Modifier#modifier.pos,
            PlayerPos = Player#player.pos,
            
            %% Raio do jogador = 15, Raio do modificador = 10
            Distance = geometry:dist(ModifierPos, PlayerPos),
            
            if 
                Distance < 25 ->  %% 15 + 10
                    %% Atingiu - aplicar efeito do modificador
                    NewPlayer = apply_modifier_effect(Player, Modifier#modifier.type),
                    
                    %% Remover este modificador
                    RemainingMods = [M || M <- Modifiers, M =/= Modifier],
                    
                    {hit, Modifier, NewPlayer, RemainingMods};
                true ->
                    Acc
            end
        end,
        no_hit,
        Modifiers
    ).

apply_modifier_effect(Player, ModifierType) ->
    case ModifierType of
        green ->
            %% Aumentar velocidade do projétil
            Player#player{projectile_speed = Player#player.projectile_speed * 1.5};
        red ->
            %% Aumentar cooldown (disparos mais lentos)
            Player#player{projectile_cooldown = Player#player.projectile_cooldown * 1.5};
        blue ->
            %% Diminuir cooldown (disparos mais rápidos)
            Player#player{projectile_cooldown = max(100, Player#player.projectile_cooldown * 0.7)};
        orange ->
            %% Diminuir velocidade do projétil
            Player#player{projectile_speed = max(2.0, Player#player.projectile_speed * 0.7)}
    end.

handle_keyboard_input(GameState, Username, Key) ->
    %% Encontrar o jogador
    Player = find_player(Username, GameState#game_state.players),
    
    %% Atualizar jogador baseado no input
    NewPlayer = case Key of
        "w" ->
            %% Acelerar para cima
            Player#player{speed = min(10.0, Player#player.speed + 0.5), angle = 270 * math:pi() / 180};
        "s" ->
            %% Acelerar para baixo
            Player#player{speed = min(10.0, Player#player.speed + 0.5), angle = 90 * math:pi() / 180};
        "a" ->
            %% Acelerar para esquerda
            Player#player{speed = min(10.0, Player#player.speed + 0.5), angle = 180 * math:pi() / 180};
        "d" ->
            %% Acelerar para direita
            Player#player{speed = min(10.0, Player#player.speed + 0.5), angle = 0};
        _ ->
            %% Sem mudança
            Player
    end,
    
    %% Atualizar estado do jogo
    NewPlayers = replace_player(NewPlayer, GameState#game_state.players),
    GameState#game_state{players = NewPlayers}.

handle_mouse_position(GameState, _Username, _MousePos) ->
    %% Esta função mantém a posição do rato para cada jogador
    %% Não é necessário implementar completamente para este jogo
    GameState.

handle_fire(GameState, Username, Angle, Speed) ->
    io:format("DEBUG: handle_fire chamado: Username=~p, Angle=~p, Speed=~p~n", 
              [Username, Angle, Speed]),
    
    % Encontrar o jogador
    Player = find_player(Username, GameState#game_state.players),
    
    % Verificar cooldown
    Now = os:timestamp(),
    TimeSinceLastFire = timer:now_diff(Now, Player#player.last_projectile_time) / 1000,  % em ms
    
    io:format("DEBUG: TimeSinceLastFire=~p, Cooldown=~p~n", 
              [TimeSinceLastFire, Player#player.projectile_cooldown]),
    
    if
        TimeSinceLastFire >= Player#player.projectile_cooldown ->
            % Criar novo projétil
            {X, Y} = Player#player.pos,
            
            % Garantir que o ângulo é um float
            AngleRad = case is_list(Angle) of
                true -> 
                    try list_to_float(Angle)
                    catch error:badarg -> 
                        % Caso seja um inteiro representado como string
                        try float(list_to_integer(Angle))
                        catch error:_ -> 0.0 % valor padrão em caso de erro
                        end
                    end;
                false -> Angle
            end,
            
            % Garantir que a velocidade é um float
            SpeedVal = case is_list(Speed) of
                true -> 
                    try list_to_float(Speed)
                    catch error:badarg -> 
                        % Caso seja um inteiro representado como string
                        try float(list_to_integer(Speed))
                        catch error:_ -> 5.0 % valor padrão em caso de erro
                        end
                    end;
                false -> Speed
            end,
            
            % Calcular direção baseada no ângulo
            DirX = math:cos(AngleRad),
            DirY = math:sin(AngleRad),
            
            % Registar informação de depuração
            io:format("DEBUG: Criando projétil: Username=~p, Posição=(~p,~p), Ângulo=~p, Velocidade=~p, Direção=(~p,~p)~n", 
                      [Username, X, Y, AngleRad, SpeedVal, DirX, DirY]),
            
            % Criar o projétil
            NewProjectile = #projectile{
                pos = {X, Y},
                dir = {DirX, DirY},
                speed = SpeedVal,
                owner = Username
            },
            
            % Atualizar jogador com horário do último disparo
            NewPlayer = Player#player{last_projectile_time = Now},
            
            % Atualizar estado do jogo
            NewPlayers = replace_player(NewPlayer, GameState#game_state.players),
            NewProjectiles = [NewProjectile | GameState#game_state.projectiles],
            
            GameState#game_state{
                players = NewPlayers,
                projectiles = NewProjectiles
            };
        true ->
            % Cooldown não terminado, sem mudanças
            io:format("DEBUG: Tempo de recarga não terminado para ~p (Tempo desde último disparo: ~p ms, Cooldown necessário: ~p ms)~n", 
                      [Username, TimeSinceLastFire, Player#player.projectile_cooldown]),
            GameState
    end.

handle_game_over(GameState) ->
    %% Encontrar jogador com maior pontuação
    case GameState#game_state.players of
        [Player1, Player2] ->
            if
                Player1#player.score > Player2#player.score ->
                    %% Jogador 1 vence
                    ?MODULE ! {gameover, Player1#player.username, Player2#player.username, self()};
                Player2#player.score > Player1#player.score ->
                    %% Jogador 2 vence
                    ?MODULE ! {gameover, Player2#player.username, Player1#player.username, self()};
                true ->
                    %% Empate
                    ?MODULE ! {game_draw, Player1#player.username, Player2#player.username, self()}
            end;
        [Player] ->
            %% Apenas um jogador - vence automaticamente
            ?MODULE ! {gameover, Player#player.username, "no_opponent", self()};
        [] ->
            %% Sem jogadores - encerrar jogo
            ?MODULE ! {game_ended, self()}
    end,
    
    %% Encerrar processo do jogo
    exit(normal).

send_game_state(GameState) ->
    %% Formatar estado do jogo para cada jogador
    [send_player_state(P, GameState) || P <- GameState#game_state.players].

send_player_state(Player, GameState) ->
    %% Formatar informações dos jogadores
    PlayerInfos = format_players(GameState#game_state.players, Player),
    
    %% Formatar informações dos projéteis
    ProjectileInfos = format_projectiles(GameState#game_state.projectiles, Player),
    
    %% Formatar informações dos modificadores
    ModifierInfos = format_modifiers(GameState#game_state.modifiers, Player),
    
    %% Formatar tempo da partida
    TimeInfo = integer_to_list(timer:now_diff(os:timestamp(), GameState#game_state.start_time) div 1000000),
    
    %% Combinar todas as informações
    GameInfo = string:join([PlayerInfos, ProjectileInfos, ModifierInfos, TimeInfo], "|"),
    
    %% Enviar para o jogador
    Player#player.pid ! GameInfo.

format_players(Players, CurrentPlayer) ->
    %% Formatar informações de cada jogador, ajustando coordenadas relativas ao jogador atual
    {CurrentX, CurrentY} = CurrentPlayer#player.pos,
    
    PlayerStrings = [format_player(P, CurrentX, CurrentY) || P <- Players],
    string:join(PlayerStrings, "$").

format_player(Player, ReferenceX, ReferenceY) ->
    %% Calcular posição relativa
    {X, Y} = Player#player.pos,
    RelX = X - ReferenceX,
    RelY = Y - ReferenceY,
    
    %% Formatar string do jogador
    string:join([
        Player#player.username,
        atom_to_list(Player#player.color),
        float_to_list(ensure_float(RelX)),
        float_to_list(ensure_float(RelY)),
        float_to_list(ensure_float(Player#player.angle)),
        integer_to_list(Player#player.score),
        integer_to_list(Player#player.level)
    ], " ").

%% Função auxiliar para garantir que o valor é float
ensure_float(X) when is_integer(X) -> float(X);
ensure_float(X) when is_float(X) -> X.

format_projectiles(Projectiles, CurrentPlayer) ->
    %% Formatar informações de cada projétil
    {CurrentX, CurrentY} = CurrentPlayer#player.pos,
    
    ProjectileStrings = [format_projectile(P, CurrentX, CurrentY) || P <- Projectiles],
    string:join(ProjectileStrings, "$").

format_projectile(Projectile, ReferenceX, ReferenceY) ->
    %% Calcular posição relativa
    {X, Y} = Projectile#projectile.pos,
    RelX = X - ReferenceX,
    RelY = Y - ReferenceY,
    
    {DirX, DirY} = Projectile#projectile.dir,
    Angle = math:atan2(DirY, DirX),
    
    %% Formatar string do projétil
    string:join([
        float_to_list(ensure_float(RelX)),
        float_to_list(ensure_float(RelY)),
        float_to_list(ensure_float(Angle)),
        float_to_list(ensure_float(Projectile#projectile.speed)),
        Projectile#projectile.owner
    ], " ").

format_modifiers(Modifiers, CurrentPlayer) ->
    %% Formatar informações de cada modificador
    {CurrentX, CurrentY} = CurrentPlayer#player.pos,
    
    ModifierStrings = [format_modifier(M, CurrentX, CurrentY) || M <- Modifiers],
    string:join(ModifierStrings, "$").

format_modifier(Modifier, ReferenceX, ReferenceY) ->
    %% Calcular posição relativa
    {X, Y} = Modifier#modifier.pos,
    RelX = X - ReferenceX,
    RelY = Y - ReferenceY,
    
    %% Formatar string do modificador
    string:join([
        float_to_list(ensure_float(RelX)),
        float_to_list(ensure_float(RelY)),
        atom_to_list(Modifier#modifier.type)
    ], " ").

%% -----------------------------------
%% Acceptor e cliente iniciam aqui
%% -----------------------------------

acceptor(LSock) ->
    ResTCP = gen_tcp:accept(LSock),
    spawn(fun() -> acceptor(LSock) end),
    case ResTCP of
        {error, Reason} -> io:fwrite("Erro - Não foi possível conectar ao TCP.\n"), Reason;
        {ok, Sock} -> client(Sock)
    end.

client(Sock) ->
    receive
        {tcp, _, Data} ->
            String = binary_to_list(string:trim(Data, trailing, "\n")),
            handleClientInput(String, Sock),
            client(Sock);
        {tcp_closed, _} ->
            ok;
        {tcp_error, _, _} ->
            ok
    end.

handleClientInput(String, Sock) ->
    io:format("DEBUG: Recebida mensagem: ~p~n", [String]),  % Adicionar log para debug
    case string:split(String, ":") of
        ["create_account", Info] ->
            [Username, Password] = string:split(Info, " "),
            ?MODULE ! {create_account, Username, Password, self()},
            receive
                done -> gen_tcp:send(Sock, "done\n");
                user_exists -> gen_tcp:send(Sock, "user_exists\n");
                invalid_password -> gen_tcp:send(Sock, "invalid_password\n")
            end;
        ["remove_account", Info] ->
            [Username, Password] = string:split(Info, " "),
            ?MODULE ! {remove_account, Username, Password, self()},
            receive
                done -> gen_tcp:send(Sock, "done\n");
                invalid_account -> gen_tcp:send(Sock, "invalid_account\n");
                invalid_password -> gen_tcp:send(Sock, "invalid_password\n")
            end;
        ["logout", Info] ->
            [Username, Password] = string:split(Info, " "),
            ?MODULE ! {logout, Username, Password, self()},
            receive
                done -> gen_tcp:send(Sock, "done\n");
                invalid_account -> gen_tcp:send(Sock, "invalid_account\n");
                invalid_password -> gen_tcp:send(Sock, "invalid_password\n")
            end;
        ["login", Info] ->
            [Username, Password] = string:split(Info, " "),
            ?MODULE ! {login, Username, Password, self()},
            receive
                done -> gen_tcp:send(Sock, "done\n");
                invalid_account -> gen_tcp:send(Sock, "invalid_account\n");
                invalid_password -> gen_tcp:send(Sock, "invalid_password\n")
            end;
        ["leaderboard", _] ->
            ?MODULE ! {leaderboard, self()},
            receive
                Users -> 
                    UserList = [string:join([Username, integer_to_list(Level)], " ") || {Username, Level} <- Users],
                    Res = string:join(UserList, "|"),
                    io:format("~w ~p~n", [length(UserList), Res]),
                    gen_tcp:send(Sock, string:join([Res, "\n"], ""))
            end;
        ["online", _] ->
            ?MODULE ! {online, self()},
            receive
                Users ->
                    Res = string:join(Users, " "),
                    io:format("~p~n", [Res]),
                    gen_tcp:send(Sock, string:join([Res, "\n"], ""))
            end;
        ["join", Info] ->
            [Username, Password] = string:split(Info, " "),
            ?MODULE ! {join, Username, Password, self()},
            receive
                {done, Party} ->
                    gen_tcp:send(Sock, "done\n"),
                    clientGame(Sock, Party, Username);
                full_server ->
                    gen_tcp:send(Sock, "full_server\n");
                invalid_auth ->
                    gen_tcp:send(Sock, "invalid_auth\n")
            end;
        ["keyboard", Info] ->
            io:format("DEBUG: Recebido comando keyboard: ~p~n", [Info]),
            % Dividir a informação em username e key
            Parts = string:tokens(Info, " "),
            case Parts of
                [Username, KeyInfo] ->
                    self() ! {keyboard, Username, KeyInfo};
                _ ->
                    io:format("Formato inválido de comando de teclado: ~p~n", [Info])
            end;
        ["mouse", Info] ->
            io:format("DEBUG: Recebido comando mouse: ~p~n", [Info]),
            % Dividir a informação em username e posição do mouse
            Parts = string:tokens(Info, " "),
            case Parts of
                [Username | MouseInfo] ->
                    % Recriar a string da posição do mouse
                    MouseInfoStr = string:join(MouseInfo, " "),
                    self() ! {mouse, Username, MouseInfoStr};
                _ ->
                    io:format("Formato inválido de comando de mouse: ~p~n", [Info])
            end;
        ["fire", Info] ->
            % Imprimir mais informações para depuração
            io:format("DEBUG: Recebido comando fire com Info: ~p~n", [Info]),
    
            % Tokenize com tratamento mais robusto
            CleanInfo = string:trim(Info),
            Tokens = string:tokens(CleanInfo, " \t\n"),
    
            io:format("DEBUG: Tokens extraídos: ~p~n", [Tokens]),
    
            case Tokens of
                [Username, Angle, Speed] ->
                    % Enviar mensagem formatada corretamente para o jogo
                    io:format("DEBUG: Processando disparo: Username=~p, Angle=~p, Speed=~p~n", 
                              [Username, Angle, Speed]),
                    self() ! {fire, Username, Angle, Speed, self()};
                _ ->
                    io:format("Formato inválido de comando de disparo: ~p (tokens: ~p)~n", 
                              [Info, Tokens])
            end;
        _ -> 
            io:fwrite("Sintaxe incorreta na requisição TCP: ~p~n", [String])
    end.

clientGame(Sock, Party, Username) ->
    receive
        leave_done -> 
            gen_tcp:send(Sock, "done\n"),
            client(Sock);
        {tcp, _, Data} ->
            [DataString, _] = string:split(binary_to_list(Data), ":"),
            case DataString of
                "leave" -> Party ! {leave, Username, self()};
                _ -> io:fwrite("Sintaxe incorreta na requisição TCP.\n")
            end,
            clientGame(Sock, Party, Username);
        {tcp_closed, _} ->
            Party ! {leave, Username, self()};
        {tcp_error, _} ->
            Party ! {leave, Username, self()};
        {start, GamePid} ->
            gen_tcp:send(Sock, "start\n"),
            clientGameLoop(Sock, GamePid, Username);
        _ ->
            clientGame(Sock, Party, Username)
    end.

clientGameLoop(Sock, GamePid, Username) ->
    receive
        leave_done -> 
            gen_tcp:send(Sock, "done\n"),
            client(Sock);
        winner ->
            gen_tcp:send(Sock, "winner\n"),
            client(Sock);
        draw ->
            gen_tcp:send(Sock, "draw\n"),
            client(Sock);
        defeat ->
            gen_tcp:send(Sock, "defeat\n"),
            client(Sock);
        {tcp, _, Data} ->
            DataString = string:trim(binary_to_list(Data), trailing, "\n"),
            io:format("DEBUG: Recebida mensagem TCP no clientGameLoop: ~p~n", [DataString]),
            
            case string:split(DataString, ":") of
                ["keyboard", Info] ->
                    io:format("DEBUG: Processando comando de teclado: ~p~n", [Info]),
                    GamePid ! {keyboard, Username, Info, self()};
                ["mouse", Info] ->
                    io:format("DEBUG: Processando comando de mouse: ~p~n", [Info]),
                    GamePid ! {mouse, Username, Info, self()};
                ["fire", Info] ->
                    io:format("DEBUG: Processando comando de disparo no clientGameLoop: ~p~n", [Info]),
                    
                    % Dividir a informação em tokens
                    CleanInfo = string:trim(Info),
                    Tokens = string:tokens(CleanInfo, " \t\n"),
                    
                    io:format("DEBUG: Tokens extraídos no clientGameLoop: ~p~n", [Tokens]),
                    
                    case length(Tokens) of
                        2 -> 
                            [Angle, Speed] = Tokens,
                            % Enviar mensagem formatada corretamente para o jogo
                            io:format("DEBUG: Encaminhando disparo para GamePid: Username=~p, Angle=~p, Speed=~p~n", 
                                      [Username, Angle, Speed]),
                            GamePid ! {fire, Username, Angle, Speed, self()};
                        _ ->
                            io:format("Formato inválido de comando de disparo no clientGameLoop: ~p (tokens: ~p)~n", 
                                      [Info, Tokens])
                    end;
                ["leave", _] -> 
                    io:format("DEBUG: Processando comando de saída~n"),
                    GamePid ! {leave, Username, self()};
                _ ->
                    io:format("DEBUG: Comando desconhecido: ~p~n", [DataString])
            end,
            clientGameLoop(Sock, GamePid, Username);
        {tcp_closed, _} -> 
            io:format("DEBUG: Conexão TCP fechada~n"),
            GamePid ! {leave, Username, self()};
        {tcp_error, _} -> 
            io:format("DEBUG: Erro de conexão TCP~n"),
            GamePid ! {leave, Username, self()};
        Info ->
            io:format("DEBUG: Enviando informação para o cliente: ~p~n", [Info]),
            gen_tcp:send(Sock, Info ++ "\n"),
            clientGameLoop(Sock, GamePid, Username)
    end.

%% Função auxiliar para formatação do jogo (função de suporte)
parseGame([], List) -> string:join(List, "|");
parseGame([{Player, {_From, Color, {X, Y}, Angle, _Speed, Level, Score}} | Tail], List) ->
    InfoPlayer = string:join([Player, atom_to_list(Color), float_to_list(X), float_to_list(Y), float_to_list(Angle), integer_to_list(Score), integer_to_list(Level)], " "),
    parseGame(Tail, [InfoPlayer | List]).