package io.github.tommasobenatti.ncd;

import com.google.gson.JsonParser;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.Proxy;
import java.util.Optional;
import java.nio.charset.StandardCharsets;
import net.kyori.adventure.nbt.BinaryTag;
import net.kyori.adventure.nbt.CompoundBinaryTag;
import net.kyori.adventure.nbt.ListBinaryTag;

/** Runs against each real proxy distribution, outside the production JAR. */
public final class ProxyProbe {
    private static int assertions;
    private static final String JSON = "{\"text\":\"click\",\"color\":\"gold\",\"click_event\":{\"action\":\"run_command\",\"command\":\"/server lobby\"}}";
    public static void main(String[] args) throws Exception {
        for (int protocol = 771; protocol <= 779; protocol++) {
            if (args[0].equals("velocity")) {
                Class<?> versionClass = Class.forName("com.velocitypowered.api.network.ProtocolVersion");
                Object supported = versionClass.getMethod("getProtocolVersion", int.class).invoke(null, protocol);
                if ((int) Reflect.call(supported, "getProtocol") == protocol) velocity(protocol);
            } else bungee(protocol);
        }
        System.out.println("NCD_PROXY_PASS " + args[0] + " assertions=" + assertions);
    }

    private static void velocity(int protocolNumber) throws Exception {
        Class<?> protocol = Class.forName("com.velocitypowered.api.network.ProtocolVersion");
        Object version = protocol.getMethod("getProtocolVersion", int.class).invoke(null, protocolNumber);
        var adapter = new VelocityPackets(version);
        Class<?> holder = Class.forName("com.velocitypowered.proxy.protocol.packet.chat.ComponentHolder");
        Object content = holder.getConstructor(protocol, String.class).newInstance(version, JSON);
        Class<?> type = Class.forName("com.velocitypowered.proxy.protocol.packet.chat.ChatType");
        Object chatType = type.getField("SYSTEM").get(null);
        Class<?> packetType = Class.forName("com.velocitypowered.proxy.protocol.packet.chat.SystemChatPacket");
        Object packet = packetType.getConstructor(holder, type).newInstance(content, chatType);
        malformedVelocityChat(adapter, version, chatType, packet);
        CallbackProbe.run(adapter, version, chatType, packetType, holder);
        var clicks = new CommandClicks(() -> 0, 100, 10000, "proxy");
        Object fixed = adapter.rewrite(packet, clicks);
        check(fixed != packet, "proxy message rewritten");
        Object next = Reflect.call(fixed, "getComponent");
        String json = (String) Reflect.call(next, "getJson");
        var event = JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("click_event");
        String token = event.get("id").getAsString();
        check(event.get("action").getAsString().equals("custom"), "custom click");
        check(clicks.resolve(token).orElseThrow().equals("server lobby"), "proxy command");
        check(adapter.rewrite(fixed, clicks) == fixed, "idempotent");
        // Native binary component roundtrip; exercises the format actually sent over the wire.
        Reflect.call(next, "getBinaryTag");
        check(Reflect.call(next, "getComponent") != null, "native component valid");
        var errors = new java.util.ArrayList<Exception>();
        var channel = new EmbeddedChannel();
        channel.pipeline().addLast("frame-decoder", new ChannelInboundHandlerAdapter());
        Class<?> directionType = Class.forName("com.velocitypowered.proxy.protocol.ProtocolUtils$Direction");
        Class<?> stateType = Class.forName("com.velocitypowered.proxy.protocol.StateRegistry");
        Class<?> decoderType = Class.forName("com.velocitypowered.proxy.protocol.netty.MinecraftDecoder");
        var decoder = (ChannelInboundHandlerAdapter) decoderType.getConstructor(directionType)
                .newInstance(directionType.getField("SERVERBOUND").get(null));
        decoderType.getMethod("setState", stateType).invoke(decoder, stateType.getField("PLAY").get(null));
        decoderType.getMethod("setProtocolVersion", protocol).invoke(decoder, version);
        channel.pipeline().addLast("minecraft-decoder", decoder);
        channel.pipeline().addLast(new ClickHandler(adapter, clicks, errors::add));
        Class<?> custom = Class.forName("com.velocitypowered.proxy.protocol.packet.ServerboundCustomClickActionPacket");
        var bytes = Unpooled.buffer();
        byte[] id = token.getBytes(StandardCharsets.UTF_8);
        int len = id.length;
        while ((len & ~127) != 0) { bytes.writeByte((len & 127) | 128); len >>>= 7; }
        bytes.writeByte(len).writeBytes(id).writeByte(1).writeByte(0);
        Object input = custom.getConstructor().newInstance();
        custom.getMethod("replace", io.netty.buffer.ByteBuf.class).invoke(input, bytes);
        channel.writeInbound(input);
        Object command = channel.readInbound();
        check(command != null && command.getClass().getSimpleName().equals("UnsignedPlayerCommandPacket"), "native decoder accepted command");
        check(Reflect.call(command, "getCommand").equals("server lobby"), "command preserved");
        check(bytes.refCnt() == 0, "incoming buffer released");
        check(errors.isEmpty(), "no errors");
        channel.finishAndReleaseAll();
        var rawClick = Unpooled.buffer(); rawClick.writeByte(protocolNumber >= 775 ? 0x44 : 0x41);
        rawClick.writeByte(id.length).writeBytes(id).writeByte(1).writeByte(0);
        check(adapter.clickId(rawClick).equals(token), "raw click uses actual client protocol");
        check(rawClick.readerIndex() == 0, "raw click reader index preserved");
        rawClick.release();
        for (byte[] malformed : new byte[][]{new byte[]{(byte)0x80}, new byte[]{(byte)0xff,(byte)0xff,(byte)0xff,(byte)0xff,0x7f}, new byte[]{(byte)0x80,0}}) {
            var bad = Unpooled.buffer(); bad.writeByte(protocolNumber >= 775 ? 0x44 : 0x41).writeBytes(malformed);
            boolean rejected = false; try { adapter.clickId(bad); } catch (MalformedClickException expected) { rejected = true; }
            check(rejected, "malformed VarInt rejected"); bad.release();
        }
        var livePaper = new CommandClicks(() -> 0, 100, 10000, "paper");
        String liveToken = livePaper.register("must_pass_proxy_policy").orElseThrow();
        check(clicks.importRegistration(livePaper.drainExports().getFirst()), "overlong test imports a backend alias");
        check(clicks.resolve(liveToken).isPresent(), "overlong test starts with a valid capability");
        byte[] liveId = liveToken.getBytes(StandardCharsets.UTF_8);
        var overlong = Unpooled.buffer();
        overlong.writeByte((protocolNumber >= 775 ? 0x44 : 0x41) | 128).writeByte(0);
        overlong.writeByte(liveId.length).writeBytes(liveId).writeByte(1).writeByte(0);
        var protectedChannel = new EmbeddedChannel(new ClickHandler(adapter, clicks, ex -> { throw new AssertionError(ex); }));
        protectedChannel.writeInbound(overlong);
        check(!protectedChannel.isActive(), "overlong packet ID cannot bypass proxy policy");
        check(protectedChannel.readInbound() == null, "overlong packet never forwarded to backend");
        check(overlong.refCnt() == 0, "malformed packet released");
        protectedChannel.finishAndReleaseAll();
        var alias = new CommandClicks(() -> 0, 100, 10000, "paper");
        String aliasToken = alias.register("proxy_must_check").orElseThrow();
        var registration = alias.drainExports().getFirst();
        Class<?> plugin = Class.forName("com.velocitypowered.proxy.protocol.packet.PluginMessagePacket");
        Object frame = plugin.getConstructor(String.class, io.netty.buffer.ByteBuf.class).newInstance(RegistrationFrame.CHANNEL, Unpooled.wrappedBuffer(RegistrationFrame.encode(registration)));
        check(adapter.control(frame, clicks), "server registration accepted");
        check(clicks.resolve(aliasToken).orElseThrow().equals("proxy_must_check"), "non-system paper alias resolved at proxy");
        adapter.release(frame);
        // Server-only registrations cover opaque chat; no client echo metadata is needed.
        var paper = new CommandClicks(() -> 0, 100, 10000, "paper");
        String paperJson = paper.rewrite(JsonParser.parseString(JSON)).toString();
        Object backend = packetType.getConstructor(holder, type).newInstance(holder.getConstructor(protocol, String.class).newInstance(version, paperJson), chatType);
        paper.drainExports().forEach(exported -> check(clicks.importRegistration(exported), "paper alias imported"));
        check(adapter.rewrite(backend, clicks) == backend, "already registered clicks need no second rewrite");
        var raw = Unpooled.buffer();
        raw.writeByte((int) Reflect.get(adapter, "systemChatId")); // 1.21.6 system chat packet ID
        Object direction = Class.forName("com.velocitypowered.proxy.protocol.ProtocolUtils$Direction").getField("CLIENTBOUND").get(null);
        Reflect.method(packetType, "encode", 3).invoke(packet, raw, direction, version);
        int reader = raw.readerIndex();
        ByteBuf rewritten = (ByteBuf) adapter.rewrite(raw, clicks);
        check(rewritten != raw && rewritten.readUnsignedByte() == (int) Reflect.get(adapter, "systemChatId"),
                "proxy-only raw backend run_command is converted");
        check(raw.readerIndex() == reader, "original raw buffer untouched");
        rewritten.release();
        raw.release();
    }

    // Load Adventure NBT only on Velocity. BungeeCord runs this probe without those classes.
    private static final class CallbackProbe {
        static void run(VelocityPackets adapter, Object version, Object chatType,
                Class<?> packetType, Class<?> holder) throws Exception {
            var content = holder.getConstructor(version.getClass(), BinaryTag.class);
            var packet = packetType.getConstructor(holder, chatType.getClass());
            var payload = CompoundBinaryTag.builder().putIntArray("id", new int[]{1, 2, 3, 4}).build();
            var callback = CompoundBinaryTag.builder().putString("action", "custom")
                    .putString("id", "paper:click_callback").put("payload", payload).build();
            var button = CompoundBinaryTag.builder().putString("text", "run_command").put("click_event", callback).build();
            var clicks = new CommandClicks(() -> 0, 100, 10000, "proxy");
            var errors = new java.util.ArrayList<Exception>();
            var channel = new EmbeddedChannel(new ClickHandler(adapter, clicks, errors::add));
            try {
                Object original = packet.newInstance(content.newInstance(version, button), chatType);
                channel.writeOutbound(original);
                check(channel.readOutbound() == original, "callback-only packet forwarded unchanged");
                check(errors.isEmpty() && clicks.size() == 0, "Paper callback needs no Adventure conversion or registration: " + errors);
                check(Reflect.get(Reflect.call(original, "getComponent"), "json") == null, "callback stays binary");
                var callbackBytes = Unpooled.buffer();
                try {
                    callbackBytes.writeByte((int) Reflect.get(adapter, "systemChatId"));
                    Reflect.method(packetType, "encode", 3).invoke(original, callbackBytes, Reflect.get(adapter, "direction"), version);
                    channel.writeOutbound(callbackBytes);
                    check(channel.readOutbound() == callbackBytes && callbackBytes.readerIndex() == 0,
                            "callback with literal run_command text stays untouched on the wire");
                    check(errors.isEmpty() && clicks.size() == 0, "no conversion error on raw callback");
                } finally {
                    callbackBytes.release();
                }
                var command = CompoundBinaryTag.builder().putString("action", "run_command")
                        .putString("command", "/server lobby").build();
                var second = CompoundBinaryTag.builder().putString("text", "join").put("click_event", command).build();
                var mixed = CompoundBinaryTag.builder().putString("text", "").put("extra", ListBinaryTag.from(
                        java.util.List.of(button, second))).build();
                Object input = packet.newInstance(content.newInstance(version, mixed), chatType);
                Object fixed = adapter.rewrite(input, clicks);
                check(fixed != input && Reflect.call(fixed, "getType") == chatType, "mixed chat rewritten with same type");
                var result = (CompoundBinaryTag) Reflect.call(Reflect.call(fixed, "getComponent"), "getBinaryTag");
                var extra = result.getList("extra");
                check(extra.get(0).equals(button), "Paper callback retains its compound and integer array");
                var event = extra.getCompound(1).getCompound("click_event");
                check(event.getString("action").equals("custom") && event.getString("payload").equals("{}"), "command replaced");
                check(clicks.resolve(event.getString("id")).orElseThrow().equals("server lobby"), "mixed command resolved");
                check(adapter.rewrite(fixed, clicks) == fixed, "mixed chat idempotent");

                var raw = Unpooled.buffer();
                ByteBuf output = null;
                try {
                    raw.writeByte((int) Reflect.get(adapter, "systemChatId"));
                    Object direction = Reflect.get(adapter, "direction");
                    Reflect.method(packetType, "encode", 3).invoke(input, raw, direction, version);
                    output = (ByteBuf) adapter.rewrite(raw, clicks);
                    check(output != raw && raw.readerIndex() == 0, "mixed wire chat rewritten without consuming original");
                    check(output.readUnsignedByte() == (int) Reflect.get(adapter, "systemChatId"), "system chat packet ID preserved");
                    Object decoded = packetType.getConstructor().newInstance();
                    Reflect.method(packetType, "decode", 3).invoke(decoded, output, direction, version);
                    check(!output.isReadable() && Reflect.call(Reflect.call(decoded, "getComponent"), "getBinaryTag").equals(result),
                            "wire roundtrip preserves callback and command");
                } finally {
                    if (output != null && output != raw) output.release();
                    raw.release();
                }
            } finally {
                channel.finishAndReleaseAll();
            }
        }
    }

    private static void malformedVelocityChat(VelocityPackets adapter, Object version, Object chatType, Object valid) throws Exception {
        Class<?> holder = Reflect.call(valid, "getComponent").getClass();
        var content = holder.getConstructor(version.getClass(), String.class);
        var packet = valid.getClass().getConstructor(holder, chatType.getClass());
        var clicks = new CommandClicks(() -> 0, 100, 10000, "proxy");
        var errors = new java.util.ArrayList<Exception>();
        var channel = new EmbeddedChannel(new ClickHandler(adapter, clicks, errors::add));
        try {
            for (String json : new String[]{JSON + " {}", JSON.substring(0, JSON.length() - 1)}) {
                Object malformed = packet.newInstance(content.newInstance(version, json), chatType);
                channel.writeOutbound(malformed);
                check(channel.readOutbound() == malformed, "malformed system chat forwarded unchanged");
                check(clicks.size() == 0, "malformed system chat registers no commands");
                check(errors.isEmpty(), "malformed system chat emits no error: " + errors);
            }
            channel.writeOutbound(valid);
            Object rewritten = channel.readOutbound();
            check(valid.getClass().isInstance(rewritten) && rewritten != valid && clicks.size() == 1,
                    "valid chat still converted after malformed chat");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private static void bungee(int protocolNumber) throws Exception {
        Class<?> pending = Class.forName("net.md_5.bungee.api.connection.PendingConnection");
        Object connection = Proxy.newProxyInstance(pending.getClassLoader(), new Class<?>[]{pending}, (p, m, a) -> m.getName().equals("getVersion") ? protocolNumber : null);
        Class<?> player = Class.forName("net.md_5.bungee.api.connection.ProxiedPlayer");
        Object user = Proxy.newProxyInstance(player.getClassLoader(), new Class<?>[]{player}, (p, m, a) -> m.getName().equals("getPendingConnection") ? connection : null);
        var adapter = new BungeePackets((net.md_5.bungee.api.connection.ProxiedPlayer) user);
        Class<?> serializerClass = Class.forName("net.md_5.bungee.protocol.ChatSerializer");
        Object serializer = serializerClass.getMethod("forVersion", int.class).invoke(null, protocolNumber);
        Object message = serializer.getClass().getMethod("deserialize", String.class).invoke(serializer, JSON);
        Class<?> component = Class.forName("net.md_5.bungee.api.chat.BaseComponent");
        Class<?> packetClass = Class.forName("net.md_5.bungee.protocol.packet.SystemChat");
        Object packet = packetClass.getConstructor(component, int.class).newInstance(message, 0);
        var clicks = new CommandClicks(() -> 0, 100, 10000, "proxy");
        Object next = adapter.rewrite(packet, clicks);
        check(packet != next, "proxy message rewritten");
        String json = serializer.getClass().getMethod("toJson", component).invoke(serializer, Reflect.call(next, "getMessage")).toString();
        var event = JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("click_event");
        check(event.get("action").getAsString().equals("custom"), "custom survives native codec");
        String token = event.get("id").getAsString();
        check(clicks.resolve(token).orElseThrow().equals("server lobby"), "exact proxy command");
        check(adapter.rewrite(next, clicks) == next, "idempotent");
        var backendRegistry = new CommandClicks(() -> 0, 100, 10000, "paper");
        String backendAlias = backendRegistry.register("proxy_must_check").orElseThrow();
        byte[] registrationData = RegistrationFrame.encode(backendRegistry.drainExports().getFirst());
        Class<?> pluginMessage = Class.forName("net.md_5.bungee.protocol.packet.PluginMessage");
        Object registrationPacket = pluginMessage.getConstructor(String.class, byte[].class, boolean.class).newInstance(RegistrationFrame.CHANNEL, registrationData, false);
        check(adapter.control(registrationPacket, clicks), "native Bungee registration imported");
        check(clicks.resolve(backendAlias).orElseThrow().equals("proxy_must_check"), "non-system alias guarded by proxy");
        Class<?> custom = Class.forName("net.md_5.bungee.protocol.packet.CustomClickAction");
        Object click = custom.getConstructor().newInstance();
        custom.getMethod("setId", String.class).invoke(click, token);
        check(adapter.clickId(click).equals(token), "incoming click ID");
        Class<?> wrapperClass = Class.forName("net.md_5.bungee.protocol.PacketWrapper");
        Class<?> defined = Class.forName("net.md_5.bungee.protocol.DefinedPacket");
        Class<?> protocol = Class.forName("net.md_5.bungee.protocol.Protocol");
        var buffer = Unpooled.buffer();
        Object wrapper = wrapperClass.getConstructor(defined, io.netty.buffer.ByteBuf.class, protocol).newInstance(packet, buffer, protocol.getField("GAME").get(null));
        var channel = new EmbeddedChannel(new ClickHandler(adapter, clicks, e -> { throw new AssertionError(e); }));
        channel.writeOutbound(wrapper);
        check(channel.readOutbound().getClass() == packetClass, "raw backend wrapper re-encoded");
        check(buffer.refCnt() == 0, "wrapper buffer released");
        channel.finishAndReleaseAll();
        var raw = Unpooled.buffer(); raw.writeByte((int) Reflect.get(adapter, "systemChatId"));
        Object direction = Class.forName("net.md_5.bungee.protocol.ProtocolConstants$Direction").getField("TO_CLIENT").get(null);
        packetClass.getMethod("write", io.netty.buffer.ByteBuf.class, direction.getClass(), int.class).invoke(packet, raw, direction, protocolNumber);
        check(adapter.rewrite(raw, new CommandClicks(() -> 0, 100, 10000, "proxy")).getClass() == packetClass, "raw forwarded backend chat decoded");
        raw.release();
        Class<?> bossClass = Class.forName("net.md_5.bungee.netty.HandlerBoss");
        Object boss = bossClass.getConstructor().newInstance();
        Class<?> limiterClass = Class.forName("net.md_5.bungee.util.PacketLimiter");
        Object limiter = limiterClass.getConstructor(int.class, int.class).newInstance(1, 1048576);
        bossClass.getMethod("setLimiter", limiterClass).invoke(boss, limiter);
        var guarded = new EmbeddedChannel(new ClickHandler(adapter, new CommandClicks(() -> 0, 10, 1000, "proxy"), ex -> { throw new AssertionError(ex); }));
        guarded.pipeline().addLast("inbound-boss", (io.netty.channel.ChannelHandler) boss);
        for (int n = 0; n < 4; n++) {
            Object unknown = custom.getConstructor().newInstance(); custom.getMethod("setId", String.class).invoke(unknown, "ncd:proxy/junk");
            var data = Unpooled.buffer().writeByte(0);
            Object wrapped = wrapperClass.getConstructor(defined, io.netty.buffer.ByteBuf.class, protocol).newInstance(unknown, data, protocol.getField("GAME").get(null));
            guarded.writeInbound(wrapped); check(data.refCnt() == 0, "budgeted request released");
        }
        check(!guarded.isActive(), "strict native Bungee packet limit preserved for consumed junk");
        guarded.finishAndReleaseAll();
    }
    private static void check(boolean value, String label) { if (!value) throw new AssertionError(label); assertions++; }
}
