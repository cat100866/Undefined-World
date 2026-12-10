package cn.blockforge.generated.mod133be628;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

/** 客户端 → 服务器：地形生成面板上的三个按钮共用这一个包 */
public record UndefSeedPayload(String seed, String world, String biome, String range, String coords,
                               String action, String mode, String detail) implements CustomPayload {
    public static final CustomPayload.Id<UndefSeedPayload> ID =
            new CustomPayload.Id<>(UndefMod.id("seed_chunk"));

    public static final PacketCodec<RegistryByteBuf, UndefSeedPayload> CODEC =
            PacketCodec.tuple(PacketCodecs.STRING, UndefSeedPayload::seed,
                    PacketCodecs.STRING, UndefSeedPayload::world,
                    PacketCodecs.STRING, UndefSeedPayload::biome,
                    PacketCodecs.STRING, UndefSeedPayload::range,
                    PacketCodecs.STRING, UndefSeedPayload::coords,
                    PacketCodecs.STRING, UndefSeedPayload::action,
                    PacketCodecs.STRING, UndefSeedPayload::mode,
                    PacketCodecs.STRING, UndefSeedPayload::detail,
                    UndefSeedPayload::new);

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
