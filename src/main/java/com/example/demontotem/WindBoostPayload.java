package com.example.demontotem;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Сервер -> клиент: усилить подброс от Порыва ветра на булаве с Мощью (level = уровень Порыва ветра). */
public record WindBoostPayload(int level) implements CustomPayload {
    public static final CustomPayload.Id<WindBoostPayload> ID =
            new CustomPayload.Id<>(Identifier.of("demontotem", "wind_boost"));
    public static final PacketCodec<ByteBuf, WindBoostPayload> CODEC =
            PacketCodecs.VAR_INT.xmap(WindBoostPayload::new, WindBoostPayload::level);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
