package io.github.tommasobenatti.ncd;

import java.util.Collections;
import net.kyori.adventure.nbt.BinaryTag;
import net.kyori.adventure.nbt.CompoundBinaryTag;
import net.kyori.adventure.nbt.ListBinaryTag;
import net.kyori.adventure.nbt.StringBinaryTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VelocityComponentsTest {
    private final CommandClicks clicks = new CommandClicks(() -> 0, 100, 10000, "proxy");
    private final CompoundBinaryTag button = CompoundBinaryTag.builder().putString("text", "join")
            .put("click_event", CompoundBinaryTag.builder().putString("action", "run_command")
                    .putString("command", "/server lobby").build()).build();

    @Test void rewritesOnlyComponentButtonsAndKeepsOpaquePayloads() {
        var callback = CompoundBinaryTag.builder().putString("action", "custom")
                .putString("id", "paper:click_callback").put("payload", button).build();
        var original = CompoundBinaryTag.builder().putString("translate", "test").put("click_event", callback)
                .put("with", ListBinaryTag.heterogeneousListBinaryTag().add(StringBinaryTag.stringBinaryTag("plain"))
                        .add(button).build()).build();
        var result = (CompoundBinaryTag) VelocityComponents.rewrite(original, clicks);
        assertSame(callback, result.get("click_event"));
        assertEquals(1, clicks.size());
        var event = result.getList("with").getCompound(1).getCompound("click_event");
        assertEquals("custom", event.getString("action"));
        assertEquals("{}", event.getString("payload"));
        assertEquals("server lobby", clicks.resolve(event.getString("id")).orElseThrow());
        assertEquals("run_command", original.getList("with").getCompound(1).getCompound("click_event").getString("action"));
        assertSame(result, VelocityComponents.rewrite(result, clicks));
    }

    @Test void rejectsOverBudgetTreesBeforeRegisteringEarlierButtons() {
        BinaryTag deep = StringBinaryTag.stringBinaryTag("text");
        for (int i = 0; i <= CommandClicks.MAX_COMPONENT_DEPTH; i++) {
            deep = CompoundBinaryTag.builder().put("extra", deep).build();
        }
        var wide = ListBinaryTag.from(Collections.nCopies(CommandClicks.MAX_COMPONENT_NODES,
                StringBinaryTag.stringBinaryTag("")));
        var longText = StringBinaryTag.stringBinaryTag("x".repeat(CommandClicks.MAX_CHARACTERS));
        for (BinaryTag tail : new BinaryTag[]{deep, wide, longText}) {
            var source = ListBinaryTag.heterogeneousListBinaryTag().add(button).add(tail).build();
            assertSame(source, VelocityComponents.rewrite(source, clicks));
            assertEquals(0, clicks.size());
        }
    }

    @Test void invalidCommandsAndOtherActionsKeepTheOriginalPacket() {
        for (String command : new String[]{"/", "/bad\ncommand", "a".repeat(32768)}) {
            var invalid = button.put("click_event", button.getCompound("click_event").putString("command", command));
            assertSame(invalid, VelocityComponents.rewrite(invalid, clicks));
        }
        var unrelated = button.put("click_event", button.getCompound("click_event").putString("action", "suggest_command"));
        assertSame(unrelated, VelocityComponents.rewrite(unrelated, clicks));
        assertEquals(0, clicks.size());
    }
}
