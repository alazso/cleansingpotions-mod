package so.alaz.cleansingpotions.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
//? if <26.4 {
import com.mojang.brigadier.arguments.StringArgumentType;
//?}
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.LiteralCommandNode;
//? if >=26.4 {
/*import net.minecraft.commands.CommandPermissionLevels;
*///?}
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
//? if <26.4 {
import net.minecraft.commands.SharedSuggestionProvider;
//?}
import net.minecraft.commands.arguments.EntityArgument;
//? if >=26.4 {
/*import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestLiteralString;
*///?}
import net.minecraft.network.chat.Component;
//? if >=26.3 {
/*import net.minecraft.server.commands.ReloadCommand;
*///?}
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import so.alaz.cleansingpotions.CleansingPotions;
import so.alaz.cleansingpotions.config.CleansingConfig;
import so.alaz.cleansingpotions.core.CleanseMode;
import so.alaz.cleansingpotions.item.MilkItemFactory;
import so.alaz.cleansingpotions.item.MilkVariant;
import so.alaz.cleansingpotions.metrics.CleansingMetrics;
import so.alaz.cleansingpotions.metrics.FastStatsBridge;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

public final class CleansingCommand {

    //? if >=26.4 {
    /*// The command tree sent to clients carries these lists, so clients suggest them without asking the server.
    private static final SuggestionProvider<CommandSourceStack> POTIONS = SuggestLiteralString.suggestLiteral(
        Arrays.stream(CleanseMode.values()).map(CleanseMode::potionName).toArray(String[]::new));
    private static final SuggestionProvider<CommandSourceStack> VARIANTS = SuggestLiteralString.suggestLiteral(
        Arrays.stream(MilkVariant.values()).map(MilkVariant::tag).toArray(String[]::new));
    *///?} else {
    private static final SuggestionProvider<CommandSourceStack> POTIONS = (ctx, builder) ->
        SharedSuggestionProvider.suggest(Arrays.stream(CleanseMode.values()).map(CleanseMode::potionName), builder);
    private static final SuggestionProvider<CommandSourceStack> VARIANTS = (ctx, builder) ->
        SharedSuggestionProvider.suggest(Arrays.stream(MilkVariant.values()).map(MilkVariant::tag), builder);
    //?}

    private static Predicate<CommandSourceStack> gamemasters() {
        //? if >=26.4 {
        /*return Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS);
        *///?} else {
        return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);
        //?}
    }

    private static ArgumentType<String> word() {
        //? if >=26.4 {
        /*return StringArgument.word();
        *///?} else {
        return StringArgumentType.word();
        //?}
    }

    private static String string(CommandContext<CommandSourceStack> ctx, String name) {
        //? if >=26.4 {
        /*return StringArgument.getString(ctx, name);
        *///?} else {
        return StringArgumentType.getString(ctx, name);
        //?}
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("cleansingpotions")
            .requires(gamemasters())
            .then(Commands.literal("reload")
                .executes(CleansingCommand::reload))
            .then(Commands.literal("testerror")
                .executes(CleansingCommand::testError))
            .then(Commands.literal("give")
                .then(Commands.argument("potion", word())
                    .suggests(POTIONS)
                    .executes(ctx -> give(ctx, MilkVariant.REGULAR, List.of(ctx.getSource().getPlayerOrException())))
                    .then(Commands.argument("variant", word())
                        .suggests(VARIANTS)
                        .executes(ctx -> give(ctx, variantArg(ctx), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                            .executes(ctx -> give(ctx, variantArg(ctx), EntityArgument.getPlayers(ctx, "targets")))))));
        LiteralCommandNode<CommandSourceStack> node = dispatcher.register(root);
        dispatcher.register(Commands.literal("cleanse")
            .requires(gamemasters())
            .redirect(node));
    }

    private static int reload(CommandContext<CommandSourceStack> ctx) {
        boolean reloaded = CleansingPotions.reload();
        CleansingMetrics.commandExecuted();
        if (!reloaded) {
            ctx.getSource().sendFailure(Component.translatable("command.cleansingpotions.reload_failed"));
            return 0;
        }
        //? if >=26.3 {
        /*// The recipe load conditions read the config only during a data reload.
        ReloadCommand.reloadPacks(ctx.getSource().getServer().getPackRepository().getSelectedIds(), ctx.getSource());
        *///?}
        ctx.getSource().sendSuccess(() -> Component.translatable("command.cleansingpotions.reloaded"), true);
        return 1;
    }

    // Reports an intentional error, to verify FastStats error tracking end to end.
    private static int testError(CommandContext<CommandSourceStack> ctx) {
        if (!CleansingConfig.get().metrics) {
            ctx.getSource().sendFailure(
                Component.translatable("command.cleansingpotions.testerror_disabled"));
            return 0;
        }
        // backendActive resolves no dev.faststats type, so it must run before errorsWillSend: the nested
        // FastStats mod can be absent.
        if (!CleansingMetrics.backendActive() || !FastStatsBridge.errorsWillSend()) {
            ctx.getSource().sendFailure(
                Component.translatable("command.cleansingpotions.testerror_inactive"));
            return 0;
        }
        FastStatsBridge.reportTestError("command:testerror");
        CleansingMetrics.commandExecuted();
        ctx.getSource().sendSuccess(
            () -> Component.translatable("command.cleansingpotions.testerror"), true);
        return 1;
    }

    private static MilkVariant variantArg(CommandContext<CommandSourceStack> ctx) {
        return MilkVariant.fromTag(string(ctx, "variant"));
    }

    private static int give(CommandContext<CommandSourceStack> ctx, MilkVariant variant,
                            Collection<ServerPlayer> targets) throws CommandSyntaxException {
        String potion = string(ctx, "potion");
        CleanseMode mode = CleanseMode.fromPotionName(potion);
        if (mode == null) {
            ctx.getSource().sendFailure(
                Component.translatable("command.cleansingpotions.unknown_potion", potion));
            return 0;
        }
        if (variant == null) {
            ctx.getSource().sendFailure(
                Component.translatable("command.cleansingpotions.unknown_variant",
                    string(ctx, "variant")));
            return 0;
        }
        for (ServerPlayer target : targets) {
            ItemStack item = MilkItemFactory.create(variant, mode);
            if (!target.getInventory().add(item)) {
                //? if >=26.3 {
                /*ItemEntity dropped = target.createItemStackToDrop(item, false, false);
                *///?} else {
                ItemEntity dropped = target.drop(item, false);
                //?}
                // As vanilla /give does: the target can take it at once, and nobody else can.
                if (dropped != null) {
                    dropped.setNoPickUpDelay();
                    dropped.setTarget(target.getUUID());
                    //? if >=26.3 {
                    /*dropped.level().addFreshEntity(dropped);
                    *///?}
                }
            }
        }
        CleansingMetrics.commandExecuted();
        Component label = MilkItemFactory.create(variant, mode).getItemName();
        if (targets.size() == 1) {
            ServerPlayer only = targets.iterator().next();
            ctx.getSource().sendSuccess(() -> Component.translatable(
                "command.cleansingpotions.given", label, only.getDisplayName()), true);
        } else {
            ctx.getSource().sendSuccess(() -> Component.translatable(
                "command.cleansingpotions.given_many", label, targets.size()), true);
        }
        return targets.size();
    }

    private CleansingCommand() {
    }
}
