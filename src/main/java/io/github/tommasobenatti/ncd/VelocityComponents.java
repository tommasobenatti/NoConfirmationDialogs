package io.github.tommasobenatti.ncd;

import net.kyori.adventure.nbt.BinaryTag;
import net.kyori.adventure.nbt.CompoundBinaryTag;
import net.kyori.adventure.nbt.ListBinaryTag;
import net.kyori.adventure.nbt.StringBinaryTag;

/** Rewrite native chat without converting unrelated NBT (including callback payloads) to JSON. */
final class VelocityComponents {
    private VelocityComponents() { }

    static BinaryTag rewrite(BinaryTag source, CommandClicks clicks) {
        if (!(source instanceof CompoundBinaryTag || source instanceof ListBinaryTag)) return source;
        var budget = new CommandClicks.ComponentBudget();
        // Validate the entire tree before registering any command, even when a later child is oversized.
        if (!scan(source, 0, budget) || !budget.hasCommand) return source;
        return rewriteValidated(source, clicks);
    }

    private static boolean scan(BinaryTag value, int depth, CommandClicks.ComponentBudget budget) {
        if (!budget.visit(depth)) return false;
        if (value instanceof CompoundBinaryTag compound) {
            if (!budget.hasCommand && command(compound) != null) budget.hasCommand = true;
            for (String key : compound.keySet()) {
                if (!budget.charge(key) || !scan(compound.get(key), depth + 1, budget)) return false;
            }
        } else if (value instanceof ListBinaryTag list) {
            for (BinaryTag child : list) {
                if (!scan(child, depth + 1, budget)) return false;
            }
        } else if (value instanceof StringBinaryTag text) {
            return budget.charge(text.value());
        }
        return true;
    }

    private static String command(CompoundBinaryTag component) {
        if (component.get("click_event") instanceof CompoundBinaryTag event
                && "run_command".equals(event.getString("action"))
                && event.get("command") instanceof StringBinaryTag text) {
            return text.value();
        }
        return null;
    }

    private static BinaryTag rewriteValidated(BinaryTag value, CommandClicks clicks) {
        if (value instanceof ListBinaryTag list) {
            // Copy at most once per list, including mixed lists of plain text and styled components.
            ListBinaryTag.Builder<BinaryTag> copy = null;
            for (int i = 0; i < list.size(); i++) {
                BinaryTag child = list.get(i);
                BinaryTag next = rewriteValidated(child, clicks);
                if (copy == null && next != child) {
                    copy = ListBinaryTag.heterogeneousListBinaryTag(list.size());
                    for (int j = 0; j < i; j++) copy.add(list.get(j));
                }
                if (copy != null) copy.add(next);
            }
            return copy == null ? list : copy.build();
        }
        if (!(value instanceof CompoundBinaryTag component)) return value;

        CompoundBinaryTag result = component;
        String command = command(component);
        if (command != null) {
            var token = clicks.register(command);
            if (token.isPresent()) {
                result = result.put("click_event", CompoundBinaryTag.builder()
                        .putString("action", "custom").putString("id", token.get()).putString("payload", "{}").build());
            }
        }
        // Only component children can contain buttons. Custom payloads and item data are opaque.
        for (String key : component.keySet()) {
            if (!key.equals("extra") && !key.equals("with") && !key.equals("separator")) continue;
            BinaryTag child = component.get(key);
            BinaryTag next = rewriteValidated(child, clicks);
            if (next != child) result = result.put(key, next);
        }
        if (component.get("hover_event") instanceof CompoundBinaryTag hover) {
            String action = hover.getString("action");
            if (action.equals("show_text") || action.equals("show_entity")) {
                String key = action.equals("show_text") ? "value" : "name";
                BinaryTag child = hover.get(key);
                BinaryTag next = rewriteValidated(child, clicks);
                if (child != next) result = result.put("hover_event", hover.put(key, next));
            }
        }
        return result;
    }
}
