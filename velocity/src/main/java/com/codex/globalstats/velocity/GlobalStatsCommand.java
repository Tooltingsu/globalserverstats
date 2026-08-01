package com.codex.globalstats.velocity;

import com.codex.globalstats.common.StatMetric;
import com.codex.globalstats.common.StatsSnapshot;
import com.codex.globalstats.common.TopEntry;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import net.kyori.adventure.text.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class GlobalStatsCommand implements SimpleCommand {
    private static final String ADMIN_PERMISSION = "globalstats.admin";

    private final GlobalStatsVelocityPlugin plugin;

    GlobalStatsCommand(GlobalStatsVelocityPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] args = invocation.arguments();

        if (args.length == 0) {
            showOverview(source);
            return;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "top" -> showTop(source, args);
            case "player" -> showPlayer(source, args);
            case "reload" -> reload(source);
            case "help" -> showHelp(source);
            default -> source.sendMessage(text("&c未知子命令。使用 &e/gstats help &c查看帮助。"));
        }
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        String[] args = invocation.arguments();
        if (args.length <= 1) {
            List<String> options = new ArrayList<>(List.of("top", "player", "help"));
            if (invocation.source().hasPermission(ADMIN_PERMISSION)) {
                options.add("reload");
            }
            return filter(options, args.length == 0 ? "" : args[0]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("top")) {
            return filter(List.of("break", "place", "move", "deaths", "online"), args[1]);
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("player")) {
            return filter(plugin.proxy().getAllPlayers().stream().map(Player::getUsername).toList(), args[1]);
        }
        return List.of();
    }

    private void showOverview(CommandSource source) {
        StatsSnapshot snapshot = plugin.repository().snapshot();
        source.sendMessage(text("&6======== &e全服统计 &6========"));
        for (StatMetric metric : StatMetric.values()) {
            source.sendMessage(text("&7" + metric.displayName() + ": &e" + metric.format(snapshot.total(metric))));
        }

        if (source instanceof Player player) {
            Optional<StoredPlayerStats> own = plugin.repository().get(player.getUniqueId());
            source.sendMessage(text("&6-------- &e你的统计 &6--------"));
            if (own.isPresent()) {
                showStored(source, own.get());
            } else {
                source.sendMessage(text("&7还没有统计数据，游玩一会儿后会自动出现。"));
            }
        }

        source.sendMessage(text("&7使用 &e/gstats top <break|place|move|deaths|online> &7查看排行榜。"));
    }

    private void showTop(CommandSource source, String[] args) {
        if (args.length < 2) {
            source.sendMessage(text("&c用法: /gstats top <break|place|move|deaths|online>"));
            return;
        }
        Optional<StatMetric> metric = StatMetric.fromUserInput(args[1]);
        if (metric.isEmpty()) {
            source.sendMessage(text("&c未知统计项，可用: break, place, move, deaths, online"));
            return;
        }

        source.sendMessage(text("&6======== &e" + metric.get().displayName() + "排行榜 &6========"));
        source.sendMessage(text("&7名称颜色: &b真人 &7/ &f假人或未记录"));
        List<TopEntry> top = plugin.repository().top(metric.get(), 10);
        if (top.isEmpty()) {
            source.sendMessage(text("&7暂无数据。"));
            return;
        }
        for (TopEntry entry : top) {
            String nameColor = entry.realPlayer() ? "&b" : "&f";
            source.sendMessage(text("&e#" + entry.rank() + " " + nameColor + entry.playerName()
                    + " &7- &a" + metric.get().format(entry.value())));
        }
    }

    private void showPlayer(CommandSource source, String[] args) {
        if (args.length < 2) {
            source.sendMessage(text("&c用法: /gstats player <玩家名>"));
            return;
        }
        Optional<Player> online = plugin.proxy().getPlayer(args[1]);
        Optional<StoredPlayerStats> stats = online
                .flatMap(player -> plugin.repository().get(player.getUniqueId()))
                .or(() -> plugin.repository().findByName(args[1]));

        if (stats.isEmpty()) {
            source.sendMessage(text("&c找不到该玩家的统计数据。"));
            return;
        }

        StoredPlayerStats data = stats.get();
        source.sendMessage(text("&6======== &e" + data.playerName() + " 的统计 &6========"));
        showStored(source, data);
    }

    private void showStored(CommandSource source, StoredPlayerStats stats) {
        source.sendMessage(text("&7挖掘次数: &e" + StatMetric.BLOCKS_BROKEN.format(stats.blocksBroken())));
        source.sendMessage(text("&7放置次数: &e" + StatMetric.BLOCKS_PLACED.format(stats.blocksPlaced())));
        source.sendMessage(text("&7移动距离: &e" + StatMetric.MOVE_CM.format(stats.moveCentimeters())));
        source.sendMessage(text("&7死亡次数: &e" + StatMetric.DEATHS.format(stats.deaths())));
        source.sendMessage(text("&7在线时长: &e" + StatMetric.ONLINE_SECONDS.format(stats.onlineSeconds())));
    }

    private void reload(CommandSource source) {
        if (!source.hasPermission(ADMIN_PERMISSION)) {
            source.sendMessage(text("&c你没有权限重载全服统计配置。"));
            return;
        }
        try {
            plugin.reload();
            source.sendMessage(text("&aGlobalServerStats 已重载。"));
        } catch (IOException e) {
            source.sendMessage(text("&c重载失败: " + e.getMessage()));
        }
    }

    private void showHelp(CommandSource source) {
        source.sendMessage(text("&6======== &e全服统计命令 &6========"));
        source.sendMessage(text("&e/gstats &7查看全服总数和自己的统计。"));
        source.sendMessage(text("&e/gstats top <break|place|move|deaths|online> &7查看排行榜。"));
        source.sendMessage(text("&e/gstats player <玩家名> &7查看指定玩家统计。"));
        if (source.hasPermission(ADMIN_PERMISSION)) {
            source.sendMessage(text("&e/gstats reload &7重载 Velocity 端配置和 HTTP 服务。"));
        }
    }

    private Component text(String value) {
        return plugin.component(value);
    }

    private static List<String> filter(List<String> options, String prefix) {
        String normalized = prefix.toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(normalized))
                .toList();
    }
}
