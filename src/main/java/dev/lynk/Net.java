package dev.lynk;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;

final class Net {
    static Map<ResourceLocation, Double> values = Map.of(); // last received by the client
    static Result result;

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("lynk", name));
    }

    record Spin(ResourceLocation item, int count) implements CustomPacketPayload {
        static final Type<Spin> TYPE = Net.type("spin");
        static final StreamCodec<ByteBuf, Spin> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Spin::item, ByteBufCodecs.VAR_INT, Spin::count, Spin::new);
        public Type<Spin> type() { return TYPE; }
    }

    record Values(Map<ResourceLocation, Double> map) implements CustomPacketPayload {
        static final Type<Values> TYPE = Net.type("values");
        static final StreamCodec<ByteBuf, Values> CODEC = ByteBufCodecs
                .<ByteBuf, ResourceLocation, Double, Map<ResourceLocation, Double>>map(
                        HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.DOUBLE)
                .map(Values::new, Values::map);
        public Type<Values> type() { return TYPE; }
    }

    record Result(float chance, float roll) implements CustomPacketPayload {
        static final Type<Result> TYPE = Net.type("result");
        static final StreamCodec<ByteBuf, Result> CODEC = StreamCodec.composite(
                ByteBufCodecs.FLOAT, Result::chance, ByteBufCodecs.FLOAT, Result::roll, Result::new);
        public Type<Result> type() { return TYPE; }
    }
}
