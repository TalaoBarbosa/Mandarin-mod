package com.tales.mandarimcraft.net;

import com.tales.mandarimcraft.MandarimCraft;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Mensagens entre o servidor (que vê o inventário) e o cliente (que ouve o microfone). O número na frente dos nomes é a
 * versão do formato: com versões diferentes do mod nos dois lados, um não entende o outro e nada acontece, em vez de cair a conexão.
 */
public final class Payloads {
    private Payloads() {}

    private static <T extends CustomPayload> CustomPayload.Id<T> id(String name) { return new CustomPayload.Id<>(Identifier.of(MandarimCraft.MOD_ID, "v2/" + name)); }

    /** tipos de pergunta (Challenge.kind), na ordem de Rules.Kind */
    public static final int NEW = 0, COUNT = 1, REVIEW = 2;

    /**
     * servidor → cliente: diga esta palavra. Vem de novo, com o mesmo id, se a pilha mudar antes de a pergunta aparecer.
     * count = tamanho da pilha (na quantidade é a resposta); stake = quantos itens se perde ao errar; level = quanta dica
     * tirar (veja Rules.Ask).
     */
    public record Challenge(int id, String word, String item, int kind, int level, int count, int stake) implements CustomPayload {
        public static final CustomPayload.Id<Challenge> ID = Payloads.id("challenge");
        public static final PacketCodec<RegistryByteBuf, Challenge> CODEC = CustomPayload.codecOf(
                (c, b) -> { b.writeVarInt(c.id); b.writeString(c.word); b.writeString(c.item); b.writeVarInt(c.kind); b.writeVarInt(c.level); b.writeVarInt(c.count); b.writeVarInt(c.stake); },
                b -> new Challenge(b.readVarInt(), b.readString(), b.readString(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt()));
        @Override public CustomPayload.Id<? extends CustomPayload> getId() { return ID; }
    }

    /** resultado de uma pergunta (Answer.result). BROKEN = o microfone ou o reconhecimento falhou: não é culpa do jogador */
    public static final int WRONG = 0, RIGHT = 1, BROKEN = 2;

    /** cliente → servidor: a resposta */
    public record Answer(int id, int result) implements CustomPayload {
        public static final CustomPayload.Id<Answer> ID = Payloads.id("answer");
        public static final PacketCodec<RegistryByteBuf, Answer> CODEC = PacketCodec.tuple(PacketCodecs.VAR_INT, Answer::id, PacketCodecs.VAR_INT, Answer::result, Answer::new);
        @Override public CustomPayload.Id<? extends CustomPayload> getId() { return ID; }
    }

    /**
     * cliente → servidor, a cada 2 s: a pergunta continua aqui. Sem isso o servidor não sabe se o cliente está só
     * esperando ou se travou. open = já está na tela (antes disso ela espera um momento calmo e a pilha pode mudar).
     */
    public record Alive(int id, boolean open) implements CustomPayload {
        public static final CustomPayload.Id<Alive> ID = Payloads.id("alive");
        public static final PacketCodec<RegistryByteBuf, Alive> CODEC = PacketCodec.tuple(PacketCodecs.VAR_INT, Alive::id, PacketCodecs.BOOL, Alive::open, Alive::new);
        @Override public CustomPayload.Id<? extends CustomPayload> getId() { return ID; }
    }

    /** servidor → cliente: a pergunta foi cancelada, sem castigo. gone = porque o item saiu do inventário */
    public record Cancel(int id, boolean gone) implements CustomPayload {
        public static final CustomPayload.Id<Cancel> ID = Payloads.id("cancel");
        public static final PacketCodec<RegistryByteBuf, Cancel> CODEC = PacketCodec.tuple(PacketCodecs.VAR_INT, Cancel::id, PacketCodecs.BOOL, Cancel::gone, Cancel::new);
        @Override public CustomPayload.Id<? extends CustomPayload> getId() { return ID; }
    }

    /**
     * servidor → cliente: como o jogador está neste mundo, para o dicionário e os ajustes. active = o mod está ligado;
     * gap = segundos de sossego entre perguntas; learned = palavra → revisões seguidas certas; fails = palavra → erros.
     */
    public record Progress(boolean active, int gap, Map<String, Integer> learned, Map<String, Integer> fails) implements CustomPayload {
        public static final CustomPayload.Id<Progress> ID = Payloads.id("progress");
        private static final PacketCodec<ByteBuf, Map<String, Integer>> MAP = PacketCodecs.map(HashMap::new, PacketCodecs.STRING, PacketCodecs.VAR_INT);
        public static final PacketCodec<RegistryByteBuf, Progress> CODEC = PacketCodec.tuple(
                PacketCodecs.BOOL, Progress::active, PacketCodecs.VAR_INT, Progress::gap, MAP, Progress::learned, MAP, Progress::fails, Progress::new);
        @Override public CustomPayload.Id<? extends CustomPayload> getId() { return ID; }
    }
}
