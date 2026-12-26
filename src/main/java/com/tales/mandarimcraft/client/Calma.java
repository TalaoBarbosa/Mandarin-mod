package com.tales.mandarimcraft.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;

/**
 * Espera um momento calmo para perguntar (ideia do mod Learn or Die): no meio de uma luta, de um pulo ou de um mergulho
 * a pergunta chegaria na pior hora, e longe do teclado ela nem seria ouvida.
 */
final class Calma {
    private Calma() {}

    private static long hurtAt, busyUntil, activeAt;
    private static double x, z, mouseX, mouseY;
    private static float yaw, pitch;

    /** a cada tick: guarda quando ele levou dano, cavou ou usou algo e mexeu em alguma coisa pela última vez */
    static void track(MinecraftClient mc, long now) {
        ClientPlayerEntity p = mc.player;
        if (p == null) return;
        if (p.hurtTime > 0) hurtAt = now;
        boolean acting = mc.options.attackKey.isPressed() || mc.options.useKey.isPressed() || p.isUsingItem()
                || mc.interactionManager != null && mc.interactionManager.isBreakingBlock();
        if (acting) busyUntil = now + 1500;
        // com um baú aberto só o mouse mexe
        if (acting || p.getX() != x || p.getZ() != z || p.getYaw() != yaw || p.getPitch() != pitch || mc.mouse.getX() != mouseX || mc.mouse.getY() != mouseY) activeAt = now;
        x = p.getX(); z = p.getZ(); yaw = p.getYaw(); pitch = p.getPitch(); mouseX = mc.mouse.getX(); mouseY = mc.mouse.getY();
    }

    /** null = pode perguntar agora; senão, o que falta, do jeito que aparece na tela. Montado num cavalo ou barco pode. */
    static String reason(MinecraftClient mc, long now) {
        ClientPlayerEntity p = mc.player;
        if (p == null || p.isDead()) return "volte à vida";
        if (mc.options.hudHidden) return "mostre a tela de novo (F1)";   // escondida, a pergunta correria sem ele ver
        if (mc.currentScreen instanceof AjustesScreen || mc.currentScreen instanceof DicionarioScreen || mc.currentScreen instanceof TreinoScreen) return "feche esta tela";
        if (now - hurtAt < 5000) return "você levou dano";
        if (p.isSleeping()) return "você está dormindo";
        if (p.isInLava()) return "saia da lava";
        if (p.isSubmergedInWater()) return "saia da água";
        boolean supported = p.hasVehicle() || p.isOnGround() || p.isClimbing() || p.getAbilities().flying;
        if (!supported && p.isTouchingWater()) return "saia da água";
        if (p.isFallFlying() || !supported) return "você está no ar";
        if (now < busyUntil) return "termine o que está fazendo";
        if (now - activeAt > 30_000) return "mexa-se para começar";
        return null;
    }
}
