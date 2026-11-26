package zone.vao.nexoAddon.populators.orePopulator;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;

@Getter
public class OrePopulator {

    public List<Ore> ores = new ArrayList<>();

    public void addOre(Ore ore) {

        ores.add(ore);
    }

    public void removeOre(Ore ore) {
        ores.remove(ore);
    }


    public void clearOres() {
        ores.clear();
    }
}
