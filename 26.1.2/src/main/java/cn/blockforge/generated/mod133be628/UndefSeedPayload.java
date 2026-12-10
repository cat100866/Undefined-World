package cn.blockforge.generated.mod133be628;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** 客户端 → 服务器：地形生成面板上的三个按钮共用这一个包 */
public record UndefSeedPayload(String seed, String world, String biome, String range, String coords,
                               String action, String mode, String detail) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<UndefSeedPayload> TYPE =
            new CustomPacketPayload.Type<>(UndefMod.id("seed_chunk"));

    public static final StreamCodec<RegistryFriendlyByteBuf, UndefSeedPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, UndefSeedPayload::seed,
                    ByteBufCodecs.STRING_UTF8, UndefSeedPayload::world,
                    ByteBufCodecs.STRING_UTF8, UndefSeedPayload::biome,
                    ByteBufCodecs.STRING_UTF8, UndefSeedPayload::range,
                    ByteBufCodecs.STRING_UTF8, UndefSeedPayload::coords,
                    ByteBufCodecs.STRING_UTF8, UndefSeedPayload::action,
                    ByteBufCodecs.STRING_UTF8, UndefSeedPayload::mode,
                    ByteBufCodecs.STRING_UTF8, UndefSeedPayload::detail,
                    UndefSeedPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
