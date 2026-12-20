package br.com.nomepermanente;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.File;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

public class NomePermanente extends JavaPlugin implements Listener, CommandExecutor {

    private File nomesFile;
    private FileConfiguration nomesConfig;
    private File senhasFile;
    private FileConfiguration senhasConfig;

    private final Set<UUID> pendentesAuth = new HashSet<>();
    private final Set<UUID> pendentesNome = new HashSet<>();
    private final Map<UUID, String> pendenteEtapa1 = new HashMap<>();
    private final Map<UUID, String> pendenteEtapa2 = new HashMap<>();
    private final Map<UUID, BukkitTask> tarefasTitulo = new HashMap<>();

    private boolean exigirLogin;
    private int senhaMinima;
    private int senhaMaxima;
    private int nomeMinimo;
    private int nomeMaximo;
    private Pattern regexPermitido;
    private boolean bloquearDuplicados;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int PBKDF2_ITERATIONS = 10000;
    private static final int KEY_LENGTH = 256;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        carregarConfiguracoes();
        carregarArquivos();

        getServer().getPluginManager().registerEvents(this, this);

        registrarComando("registrar");
        registrarComando("login");
        registrarComando("nome");
        registrarComando("nomeetapa2");
        registrarComando("nomeconfirmar");
        registrarComando("nomenegar");
        registrarComando("nomereset");
        registrarComando("loginreset");
        registrarComando("authreload");

        for (Player player : Bukkit.getOnlinePlayers()) {
            verificarEstadoAoEntrar(player);
        }

        getLogger().info("NomePermanente v2.0 (Auth + Nome Permanente) ativado!");
    }

    @Override
    public void onDisable() {
        for (BukkitTask task : tarefasTitulo.values()) {
            if (task != null) {
                task.cancel();
            }
        }
        tarefasTitulo.clear();

        // Garante que ninguem fique sem gravidade ao desligar o servidor
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (estaTravado(player.getUniqueId())) {
                player.setGravity(true);
            }
        }

        salvarNomes();
        salvarSenhas();
    }

    private void registrarComando(String nome) {
        if (getCommand(nome) != null) {
            getCommand(nome).setExecutor(this);
        }
    }

    private void carregarConfiguracoes() {
        reloadConfig();
        FileConfiguration cfg = getConfig();
        exigirLogin = cfg.getBoolean("auth.exigir-login", true);
        senhaMinima = cfg.getInt("auth.senha-minima", 4);
        senhaMaxima = cfg.getInt("auth.senha-maxima", 32);

        nomeMinimo = cfg.getInt("nome.tamanho-minimo", 3);
        nomeMaximo = cfg.getInt("nome.tamanho-maximo", 16);
        String regex = cfg.getString("nome.regex-permitido", "^[\\p{L}0-9_ ]+$");
        regexPermitido = Pattern.compile(regex);
        bloquearDuplicados = cfg.getBoolean("nome.bloquear-duplicados", true);
    }

    private void carregarArquivos() {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }
        nomesFile = new File(getDataFolder(), "nomes.yml");
        if (!nomesFile.exists()) {
            try {
                nomesFile.createNewFile();
            } catch (IOException e) {
                getLogger().severe("Nao foi possivel criar nomes.yml: " + e.getMessage());
            }
        }
        nomesConfig = YamlConfiguration.loadConfiguration(nomesFile);

        senhasFile = new File(getDataFolder(), "senhas.yml");
        if (!senhasFile.exists()) {
            try {
                senhasFile.createNewFile();
            } catch (IOException e) {
                getLogger().severe("Nao foi possivel criar senhas.yml: " + e.getMessage());
            }
        }
        senhasConfig = YamlConfiguration.loadConfiguration(senhasFile);
    }

    private void salvarNomes() {
        try {
            if (nomesConfig != null && nomesFile != null) {
                nomesConfig.save(nomesFile);
            }
        } catch (IOException e) {
            getLogger().severe("Nao foi possivel salvar nomes.yml: " + e.getMessage());
        }
    }

    private void salvarSenhas() {
        try {
            if (senhasConfig != null && senhasFile != null) {
                senhasConfig.save(senhasFile);
            }
        } catch (IOException e) {
            getLogger().severe("Nao foi possivel salvar senhas.yml: " + e.getMessage());
        }
    }

    private String msg(String chave) {
        String raw = getConfig().getString("mensagens." + chave, "");
        return ChatColor.translateAlternateColorCodes('&', raw);
    }

    private String getNomeSalvo(UUID uuid) {
        return nomesConfig.getString("nomes." + uuid.toString());
    }

    private String getSenhaHashSalva(UUID uuid) {
        return senhasConfig.getString("senhas." + uuid.toString());
    }

    private boolean estaTravado(UUID uuid) {
        return pendentesAuth.contains(uuid) || pendentesNome.contains(uuid);
    }

    private String gerarHashSenha(String senha) {
        try {
            byte[] salt = new byte[16];
            RANDOM.nextBytes(salt);
            PBEKeySpec spec = new PBEKeySpec(senha.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] hash = skf.generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("Erro ao gerar hash da senha", e);
        }
    }

    private boolean verificarSenha(String senhaDigitada, String armazenado) {
        if (armazenado == null || !armazenado.contains(":")) {
            return false;
        }
        try {
            String[] partes = armazenado.split(":", 2);
            byte[] salt = Base64.getDecoder().decode(partes[0]);
            byte[] hashEsperado = Base64.getDecoder().decode(partes[1]);
            PBEKeySpec spec = new PBEKeySpec(senhaDigitada.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] hashCalculado = skf.generateSecret(spec).getEncoded();
            return MessageDigest.isEqual(hashEsperado, hashCalculado);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean nomeEmUso(String nomeEscolhido, UUID ignorarUuid) {
        if (!bloquearDuplicados) {
            return false;
        }
        ConfigurationSection section = nomesConfig.getConfigurationSection("nomes");
        if (section == null) {
            return false;
        }
        for (String key : section.getKeys(false)) {
            if (ignorarUuid != null && key.equalsIgnoreCase(ignorarUuid.toString())) {
                continue;
            }
            String salvo = section.getString(key);
            if (salvo != null && salvo.equalsIgnoreCase(nomeEscolhido)) {
                return true;
            }
        }
        return false;
    }

    private void aplicarNome(Player player, String nome) {
        // Mantem UUID e icone da skin no Tab, alterando apenas o nome exibido
        player.setPlayerListName(nome);
        player.setDisplayName(nome);
    }

    private void congelarJogador(Player player) {
        player.setGravity(false);
        player.setVelocity(new Vector(0, 0, 0));
        player.setFallDistance(0f);
    }

    private void liberarJogador(Player player) {
        player.setGravity(true);
        player.setFallDistance(0f);
    }

    private void verificarEstadoAoEntrar(Player player) {
        UUID uuid = player.getUniqueId();
        pendenteEtapa1.remove(uuid);
        pendenteEtapa2.remove(uuid);

        String salvo = getNomeSalvo(uuid);
        if (salvo != null && !salvo.isBlank()) {
            aplicarNome(player, salvo);
        }

        if (exigirLogin) {
            pendentesAuth.add(uuid);
            pendentesNome.remove(uuid);
            congelarJogador(player);

            boolean registrado = getSenhaHashSalva(uuid) != null;
            if (registrado) {
                player.sendMessage(msg("aviso-login"));
                iniciarTitulo(player, "titulo-login", "subtitulo-login", true);
            } else {
                player.sendMessage(msg("aviso-registrar"));
                iniciarTitulo(player, "titulo-registrar", "subtitulo-registrar", true);
            }
            return;
        }

        avancarParaNomeOuLiberar(player);
    }

    private void avancarParaNomeOuLiberar(Player player) {
        UUID uuid = player.getUniqueId();
        pendentesAuth.remove(uuid);

        String salvo = getNomeSalvo(uuid);
        if (salvo != null && !salvo.isBlank()) {
            pendentesNome.remove(uuid);
            pendenteEtapa1.remove(uuid);
            pendenteEtapa2.remove(uuid);
            pararTitulo(uuid);
            aplicarNome(player, salvo);
            liberarJogador(player);
        } else {
            pendentesNome.add(uuid);
            congelarJogador(player);
            player.sendMessage(msg("aviso-nome"));
            iniciarTitulo(player, "titulo-escolher", "subtitulo-escolher", false);
        }
    }

    private void iniciarTitulo(Player player, String chaveTitulo, String chaveSubtitulo, boolean auth) {
        UUID uuid = player.getUniqueId();
        pararTitulo(uuid);

        BukkitTask task = new BukkitRunnable() {
            @Override
            public void run() {
                boolean ativo = auth ? pendentesAuth.contains(uuid) : pendentesNome.contains(uuid);
                if (!player.isOnline() || !ativo) {
                    cancel();
                    tarefasTitulo.remove(uuid);
                    return;
                }
                player.sendTitle(msg(chaveTitulo), msg(chaveSubtitulo), 0, 50, 10);
            }
        }.runTaskTimer(this, 5L, 40L);

        tarefasTitulo.put(uuid, task);
    }

    private void pararTitulo(UUID uuid) {
        BukkitTask anterior = tarefasTitulo.remove(uuid);
        if (anterior != null) {
            anterior.cancel();
        }
    }

    private void enviarConfirmacaoEtapa1(Player player, String nomeEscolhido) {
        player.sendMessage("");
        player.sendMessage(msg("etapa1-texto").replace("%nome%", nomeEscolhido));

        TextComponent sim = new TextComponent(msg("etapa1-sim"));
        sim.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/nomeetapa2"));
        sim.setHoverEvent(new HoverEvent(
                HoverEvent.Action.SHOW_TEXT,
                new Text(msg("etapa1-sim-hover").replace("%nome%", nomeEscolhido))
        ));

        TextComponent espaco = new TextComponent("    ");

        TextComponent nao = new TextComponent(msg("etapa1-nao"));
        nao.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/nomenegar"));
        nao.setHoverEvent(new HoverEvent(
                HoverEvent.Action.SHOW_TEXT,
                new Text(msg("etapa1-nao-hover"))
        ));

        player.spigot().sendMessage(sim, espaco, nao);
        player.sendMessage("");
    }

    private void enviarConfirmacaoEtapa2(Player player, String nomeEscolhido) {
        player.sendMessage("");
        player.sendMessage(msg("etapa2-texto").replace("%nome%", nomeEscolhido));

        TextComponent confirmar = new TextComponent(msg("botao-confirmar"));
        confirmar.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/nomeconfirmar"));
        confirmar.setHoverEvent(new HoverEvent(
                HoverEvent.Action.SHOW_TEXT,
                new Text(msg("botao-confirmar-hover").replace("%nome%", nomeEscolhido))
        ));

        TextComponent espaco = new TextComponent("    ");

        TextComponent negar = new TextComponent(msg("botao-negar"));
        negar.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/nomenegar"));
        negar.setHoverEvent(new HoverEvent(
                HoverEvent.Action.SHOW_TEXT,
                new Text(msg("botao-negar-hover"))
        ));

        player.spigot().sendMessage(confirmar, espaco, negar);
        player.sendMessage("");
    }

    private UUID obterUuidPorNome(String alvoNome) {
        Player online = Bukkit.getPlayerExact(alvoNome);
        if (online != null) {
            return online.getUniqueId();
        }
        @SuppressWarnings("deprecation")
        OfflinePlayer offline = Bukkit.getOfflinePlayer(alvoNome);
        return offline.getUniqueId();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase();

        // --- Comandos de Admin ---
        if (cmd.equals("authreload")) {
            if (!sender.hasPermission("nomepermanente.admin")) {
                sender.sendMessage(ChatColor.RED + "Você não tem permissão para usar este comando.");
                return true;
            }
            carregarConfiguracoes();
            sender.sendMessage(ChatColor.GREEN + "Configurações do NomePermanente recarregadas!");
            return true;
        }

        if (cmd.equals("nomereset")) {
            if (!sender.hasPermission("nomepermanente.admin")) {
                sender.sendMessage(ChatColor.RED + "Você não tem permissão para usar este comando.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatColor.RED + "Use: /nomereset <jogador>");
                return true;
            }
            String alvoNome = args[0];
            UUID alvoUuid = obterUuidPorNome(alvoNome);
            if (getNomeSalvo(alvoUuid) == null) {
                sender.sendMessage(ChatColor.YELLOW + "Esse jogador não tinha um nome permanente salvo.");
                return true;
            }

            nomesConfig.set("nomes." + alvoUuid.toString(), null);
            salvarNomes();

            Player online = Bukkit.getPlayer(alvoUuid);
            if (online != null) {
                online.setPlayerListName(online.getName());
                online.setDisplayName(online.getName());
                if (!pendentesAuth.contains(alvoUuid)) {
                    avancarParaNomeOuLiberar(online);
                }
            }
            sender.sendMessage(ChatColor.GREEN + "Nome permanente de " + alvoNome + " resetado!");
            return true;
        }

        if (cmd.equals("loginreset")) {
            if (!sender.hasPermission("nomepermanente.admin")) {
                sender.sendMessage(ChatColor.RED + "Você não tem permissão para usar este comando.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatColor.RED + "Use: /loginreset <jogador>");
                return true;
            }
            String alvoNome = args[0];
            UUID alvoUuid = obterUuidPorNome(alvoNome);
            if (getSenhaHashSalva(alvoUuid) == null) {
                sender.sendMessage(ChatColor.YELLOW + "Esse jogador não tinha senha registrada.");
                return true;
            }

            senhasConfig.set("senhas." + alvoUuid.toString(), null);
            salvarSenhas();

            Player online = Bukkit.getPlayer(alvoUuid);
            if (online != null) {
                verificarEstadoAoEntrar(online);
            }
            sender.sendMessage(ChatColor.GREEN + "Senha de " + alvoNome + " resetada! Ele precisará usar /registrar novamente.");
            return true;
        }

        // --- Comandos de Jogador ---
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Este comando só pode ser usado por jogadores.");
            return true;
        }

        UUID uuid = player.getUniqueId();

        if (cmd.equals("registrar")) {
            if (!pendentesAuth.contains(uuid)) {
                player.sendMessage(msg("ja-logado"));
                return true;
            }
            if (getSenhaHashSalva(uuid) != null) {
                player.sendMessage(msg("ja-registrado"));
                return true;
            }
            if (args.length != 2) {
                player.sendMessage(msg("uso-registrar"));
                return true;
            }
            String senha1 = args[0];
            String senha2 = args[1];

            if (!senha1.equals(senha2)) {
                player.sendMessage(msg("senhas-diferentes"));
                return true;
            }
            if (senha1.length() < senhaMinima || senha1.length() > senhaMaxima) {
                player.sendMessage(
                        msg("senha-tamanho")
                                .replace("%min%", String.valueOf(senhaMinima))
                                .replace("%max%", String.valueOf(senhaMaxima))
                );
                return true;
            }

            senhasConfig.set("senhas." + uuid.toString(), gerarHashSenha(senha1));
            salvarSenhas();

            player.sendMessage(msg("registro-sucesso"));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
            avancarParaNomeOuLiberar(player);
            return true;
        }

        if (cmd.equals("login")) {
            if (!pendentesAuth.contains(uuid)) {
                player.sendMessage(msg("ja-logado"));
                return true;
            }
            String hashSalvo = getSenhaHashSalva(uuid);
            if (hashSalvo == null) {
                player.sendMessage(msg("nao-registrado"));
                return true;
            }
            if (args.length != 1) {
                player.sendMessage(msg("uso-login"));
                return true;
            }
            if (!verificarSenha(args[0], hashSalvo)) {
                player.sendMessage(msg("senha-incorreta"));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                return true;
            }

            player.sendMessage(msg("login-sucesso"));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
            avancarParaNomeOuLiberar(player);
            return true;
        }

        // Impede escolher nome antes de autenticar
        if (pendentesAuth.contains(uuid)) {
            player.sendMessage(msg("precisa-login-antes-nome"));
            return true;
        }

        if (cmd.equals("nome")) {
            String salvo = getNomeSalvo(uuid);
            if (salvo != null && !salvo.isBlank()) {
                player.sendMessage(msg("ja-possui-nome").replace("%nome%", salvo));
                return true;
            }
            if (args.length == 0) {
                player.sendMessage(msg("uso-nome"));
                return true;
            }

            String escolhido = String.join(" ", args).trim();
            if (escolhido.length() < nomeMinimo || escolhido.length() > nomeMaximo) {
                player.sendMessage(
                        msg("tamanho-invalido")
                                .replace("%min%", String.valueOf(nomeMinimo))
                                .replace("%max%", String.valueOf(nomeMaximo))
                );
                return true;
            }
            if (!regexPermitido.matcher(escolhido).matches()) {
                player.sendMessage(msg("caracteres-invalidos"));
                return true;
            }
            if (nomeEmUso(escolhido, uuid)) {
                player.sendMessage(msg("nome-em-uso").replace("%nome%", escolhido));
                return true;
            }

            pendenteEtapa2.remove(uuid);
            pendenteEtapa1.put(uuid, escolhido);
            enviarConfirmacaoEtapa1(player, escolhido);
            return true;
        }

        if (cmd.equals("nomeetapa2")) {
            String escolhido = pendenteEtapa1.remove(uuid);
            if (escolhido == null) {
                player.sendMessage(msg("sem-pendente"));
                return true;
            }
            if (nomeEmUso(escolhido, uuid)) {
                player.sendMessage(msg("nome-em-uso").replace("%nome%", escolhido));
                return true;
            }

            pendenteEtapa2.put(uuid, escolhido);
            enviarConfirmacaoEtapa2(player, escolhido);
            return true;
        }

        if (cmd.equals("nomeconfirmar")) {
            String pendente = pendenteEtapa2.remove(uuid);
            pendenteEtapa1.remove(uuid);
            if (pendente == null) {
                player.sendMessage(msg("sem-pendente"));
                return true;
            }
            if (getNomeSalvo(uuid) != null) {
                player.sendMessage(msg("ja-possui-nome").replace("%nome%", getNomeSalvo(uuid)));
                return true;
            }
            if (nomeEmUso(pendente, uuid)) {
                player.sendMessage(msg("nome-em-uso").replace("%nome%", pendente));
                return true;
            }

            nomesConfig.set("nomes." + uuid.toString(), pendente);
            salvarNomes();

            pendentesNome.remove(uuid);
            pararTitulo(uuid);
            aplicarNome(player, pendente);
            liberarJogador(player);

            player.sendMessage(msg("sucesso-chat").replace("%nome%", pendente));
            player.sendTitle(
                    msg("sucesso-titulo"),
                    msg("sucesso-subtitulo").replace("%nome%", pendente),
                    5, 50, 15
            );
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.0f);
            return true;
        }

        if (cmd.equals("nomenegar")) {
            boolean tinha = pendenteEtapa1.remove(uuid) != null | pendenteEtapa2.remove(uuid) != null;
            if (!tinha) {
                player.sendMessage(msg("sem-pendente"));
                return true;
            }

            player.sendMessage(msg("negado-chat"));
            player.sendTitle(msg("titulo-escolher"), msg("subtitulo-escolher"), 0, 60, 10);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
            return true;
        }

        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Atrasa 5 ticks para garantir que o Tab e o cliente ja estejam prontos
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (player.isOnline()) {
                verificarEstadoAoEntrar(player);
            }
        }, 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        pararTitulo(uuid);
        if (estaTravado(uuid)) {
            player.setGravity(true);
        }
        pendentesAuth.remove(uuid);
        pendentesNome.remove(uuid);
        pendenteEtapa1.remove(uuid);
        pendenteEtapa2.remove(uuid);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!estaTravado(player.getUniqueId())) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            Location travado = from.clone();
            travado.setYaw(to.getYaw());
            travado.setPitch(to.getPitch());
            event.setTo(travado);
            player.setVelocity(new Vector(0, 0, 0));
            player.setFallDistance(0f);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (!estaTravado(uuid)) {
            return;
        }

        String raw = event.getMessage().toLowerCase().trim();
        if (pendentesAuth.contains(uuid)) {
            if (raw.equals("/registrar") || raw.startsWith("/registrar ")
                    || raw.equals("/register") || raw.startsWith("/register ")
                    || raw.equals("/login") || raw.startsWith("/login ")) {
                return;
            }
            event.setCancelled(true);
            player.sendMessage(msg("comando-bloqueado-auth"));
            return;
        }

        if (pendentesNome.contains(uuid)) {
            if (raw.equals("/nome") || raw.startsWith("/nome ")
                    || raw.equals("/nomeetapa2")
                    || raw.equals("/nomeconfirmar")
                    || raw.equals("/nomenegar")) {
                return;
            }
            event.setCancelled(true);
            player.sendMessage(msg("comando-bloqueado-nome"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (pendentesAuth.contains(uuid)) {
            event.setCancelled(true);
            player.sendMessage(msg("comando-bloqueado-auth"));
            return;
        }
        if (pendentesNome.contains(uuid)) {
            event.setCancelled(true);
            player.sendMessage(msg("comando-bloqueado-nome"));
            return;
        }

        String salvo = getNomeSalvo(uuid);
        if (salvo != null && !salvo.isBlank()) {
            event.setFormat("<" + salvo + "> %2$s");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (estaTravado(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (estaTravado(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (estaTravado(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && estaTravado(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (estaTravado(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && estaTravado(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamageOther(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && estaTravado(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }
}
