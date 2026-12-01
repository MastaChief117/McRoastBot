package com.steelquill.mcroastbot.commands;

import com.steelquill.mcroastbot.chat.ChatListener;
import com.steelquill.mcroastbot.chat.RoastDispatcher;
import com.steelquill.mcroastbot.config.BotConfig;
import com.steelquill.mcroastbot.core.EventType;
import com.steelquill.mcroastbot.observe.ObserveGatherer;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /mroast (aliases: mroastbot, roastbot) - console + OP admin command.
 * Exposes every OP admin command and direct bot chat to the console as well as OP players.
 */
public final class MroastCommand implements CommandExecutor {
    public interface Backend {
        ChatListener.AdminActions admin();

        BotConfig config();

        RoastDispatcher dispatcher();
    }

    private record SenderContext(UUID id, String name, String obs) {
    }

    private static final UUID CONSOLE_ID = new UUID(0L, 0L);
    private static final String USAGE =
            "Usage: /mroast <status|say|keyadd|apikeyparty|keyrotation|changename|aitest|live> [args]";
    private final Backend backend;

    public MroastCommand(Backend backend) {
        this.backend = backend;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player p && !p.isOp()) {
            return true; // silent for non-ops, same policy as !-commands
        }
        if (args.length == 0) {
            sender.sendMessage(USAGE);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status", "aistatus" -> sender.sendMessage(backend.admin().status());
            case "keyadd" -> {
                if (args.length < 3) {
                    sender.sendMessage("Usage: /mroast keyadd <provider> <key>");
                    return true;
                }
                sender.sendMessage(backend.admin().addKey(args[1].toLowerCase(Locale.ROOT), args[2]));
            }
            case "apikeyparty", "keyparty" -> {
                if (args.length < 3) {
                    sender.sendMessage("Usage: /mroast apikeyparty <base-url> <key>");
                    return true;
                }
                sender.sendMessage(backend.admin().setKeyParty(args[1], args[2]));
            }
            case "keyrotation" -> {
                if (args.length < 2 || args[1].equalsIgnoreCase("status")) {
                    sender.sendMessage(backend.admin().rotationStatus());
                } else {
                    sender.sendMessage(backend.admin().setRotation(args[1]));
                }
            }
            case "changename" -> {
                if (args.length < 2) {
                    sender.sendMessage("Usage: /mroast changename <new-name>");
                    return true;
                }
                sender.sendMessage(backend.admin().setName(args[1]));
            }
            case "say", "chat", "ask" -> {
                if (args.length < 2) {
                    sender.sendMessage("Usage: /mroast say <message>");
                    return true;
                }
                String message = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).strip();
                SenderContext ctx = contextFor(sender);
                backend.dispatcher().roastDirect(ctx.id(), EventType.MENTION,
                        ctx.name() + " said: " + message, ctx.obs(), sender::sendMessage);
                sender.sendMessage("Sent to bot (" + ctx.name() + "): " + message);
            }
            case "aitest" -> {
                String canned = backend.config().debugCannedReply;
                if (canned == null || canned.isBlank()) {
                    sender.sendMessage("Test mode disabled (debug-canned-reply is empty).");
                    return true;
                }
                EventType t = parseType(args, sender);
                if (t == null) {
                    return true;
                }
                SenderContext ctx = contextFor(sender);
                backend.dispatcher().roastCanned(ctx.id(), t, ctx.name() + " self-test", ctx.obs(), canned);
                sender.sendMessage("aitest fired (" + t.name() + ").");
            }
            case "live" -> {
                EventType t = parseType(args, sender);
                if (t == null) {
                    return true;
                }
                SenderContext ctx = contextFor(sender);
                backend.dispatcher().roastDirect(ctx.id(), t, ctx.name() + " live test",
                        ctx.obs(), sender::sendMessage);
                sender.sendMessage("live request fired (" + t.name() + ") - watch chat.");
            }
            default -> sender.sendMessage(USAGE);
        }
        return true;
    }

    private static SenderContext contextFor(CommandSender sender) {
        if (sender instanceof Player p) {
            return new SenderContext(p.getUniqueId(), p.getName(), ObserveGatherer.basic(p).toCompact());
        }
        return new SenderContext(CONSOLE_ID, "console", "PLAYER:\nname: console");
    }

    private EventType parseType(String[] args, CommandSender sender) {
        if (args.length < 2) {
            return EventType.MENTION;
        }
        try {
            return EventType.valueOf(args[1].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            sender.sendMessage("Unknown type. Use: mention|craft|murder|bounty|dimension|random");
            return null;
        }
    }
}
