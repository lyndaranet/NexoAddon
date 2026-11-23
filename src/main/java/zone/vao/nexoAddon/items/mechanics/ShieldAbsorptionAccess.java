package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;

/** Paper caps absorption at MAX_ABSORPTION. Never modify a foreign base value or modifier. */
final class ShieldAbsorptionAccess implements AbsorptionShieldManager.Access {
    static final NamespacedKey CAPACITY = new NamespacedKey("nexoaddon", "shield_capacity");
    private static final NamespacedKey BRIDGE = new NamespacedKey("nexoaddon", "shield_capacity_bridge");

    @Override public double amount(Player player) { return player.getAbsorptionAmount(); }
    @Override public void amount(Player player, double amount) { player.setAbsorptionAmount(amount); }

    @Override public boolean capacity(Player player, double points) {
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_ABSORPTION);
        if (attribute == null) return false;
        // Even adding an attribute modifier invokes Paper's clamp callback. Leave an already
        // inconsistent foreign/NMS value completely untouched until its owner repairs the capacity.
        if (attribute.getValue() < amount(player)) return false;
        AttributeModifier old = attribute.getModifier(CAPACITY);
        if (old != null && old.getAmount() >= points) return attribute.getValue() > amount(player);
        // Bridge a replacement: removing the old capacity first can immediately clamp the current amount.
        AttributeModifier bridge = new AttributeModifier(BRIDGE, points, AttributeModifier.Operation.ADD_NUMBER);
        attribute.addTransientModifier(bridge);
        try {
            if (old != null) attribute.removeModifier(old);
            attribute.addTransientModifier(new AttributeModifier(CAPACITY, points, AttributeModifier.Operation.ADD_NUMBER));
        } finally { attribute.removeModifier(bridge); }
        return attribute.getValue() > amount(player);
    }

    @Override public boolean releaseCapacity(Player player) {
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_ABSORPTION);
        if (attribute == null || attribute.getModifier(CAPACITY) == null) return true;
        double base = attribute.getBaseValue(), scalar = 0, multiplier = 1;
        for (AttributeModifier modifier : attribute.getModifiers()) {
            if (modifier.getKey().equals(CAPACITY)) continue;
            switch (modifier.getOperation()) {
                case ADD_NUMBER -> base += modifier.getAmount();
                case ADD_SCALAR -> scalar += modifier.getAmount();
                case MULTIPLY_SCALAR_1 -> multiplier *= 1 + modifier.getAmount();
            }
        }
        double without = Math.max(0, base * (1 + scalar) * multiplier);
        // A plugin may have filled capacity supplied by us. Keep capacity, not health, until safe to remove.
        if (without < amount(player)) return false;
        attribute.removeModifier(CAPACITY);
        return true;
    }
}
