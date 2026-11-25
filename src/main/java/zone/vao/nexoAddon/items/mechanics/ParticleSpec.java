package zone.vao.nexoAddon.items.mechanics;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/** A configured particle: plain, or DUST with a colour. Can be shown to one player or to the whole world. */
record ParticleSpec(Particle particle, @Nullable Color color) {
    void spawn(Player player, Location at, int count, double spread) {
        if (particle == Particle.DUST) player.spawnParticle(particle, at, count, spread, spread, spread, 0, new Particle.DustOptions(color == null ? Color.RED : color, 1f));
        else player.spawnParticle(particle, at, count, spread, spread, spread, 0);
    }

    void spawn(World world, Location at, int count, double spread) {
        if (particle == Particle.DUST) world.spawnParticle(particle, at, count, spread, spread, spread, 0, new Particle.DustOptions(color == null ? Color.RED : color, 1f));
        else world.spawnParticle(particle, at, count, spread, spread, spread, 0);
    }
}
