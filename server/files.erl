-module(files).
-export([readAccounts/0, parseList/2, writeAccounts/1, parse/1, parseUser/1]).

readAccounts() ->
    ResFile = file:read_file("users.txt"),
    case ResFile of
        {error, _Reason} ->
            io:format("Arquivo users.txt não encontrado. Criando novo arquivo.~n"),
            {ok, NewFile} = file:open("users.txt", [write]),
            file:close(NewFile),
            #{};
        {ok, File} ->
            case File of
                <<>> -> 
                    io:format("Arquivo users.txt vazio.~n"),
                    #{};
                _ -> 
                    io:format("Lendo contas de usuários...~n"),
                    FileList = string:split(File, "\n"),
                    try
                        parseList(FileList, #{})
                    catch
                        E:R -> 
                            io:format("Erro ao parsear o arquivo users.txt: ~p:~p~n", [E, R]),
                            #{}
                    end
            end
    end.

parseList([], Users) -> Users;
parseList([H|T], Users) ->
    try
        [User, UserInfo] = string:split(H, "."),
        [Password, ScoreInfo] = string:split(UserInfo, "."),
        [Score, LevelInfo] = string:split(ScoreInfo, "."),
        [Level, WinsInfo] = string:split(LevelInfo, "."),
        [ConsWins, ConsLosses] = string:split(WinsInfo, "."),
        
        NewUsers = maps:put(
            binary_to_list(User), 
            {binary_to_list(Password), 
             binary_to_integer(Score), 
             false, 
             binary_to_integer(Level), 
             binary_to_integer(ConsWins), 
             binary_to_integer(ConsLosses)}, 
            Users),
            
        if
            T == [] -> NewUsers;
            true -> parseList(string:split(T, "\n"), NewUsers)
        end
    catch
        _:_ ->
            io:format("Erro ao parsear linha: ~p~n", [H]),
            if
                T == [] -> Users;
                true -> parseList(string:split(T, "\n"), Users)
            end
    end.

writeAccounts(Users) -> file:write_file("users.txt", parse(maps:to_list(Users))).

parseUser({User, {Password, Score, _LoggedIn, Level, ConsWins, ConsLosses}}) ->
    string:join([User, Password, integer_to_list(Score), 
                integer_to_list(Level), integer_to_list(ConsWins), 
                integer_to_list(ConsLosses)], ".").

parse(L) ->
    case L of
        [] -> "";
        [H] -> parseUser(H);
        [H | T] -> string:join([parseUser(H), parse(T)], "\n")
    end.