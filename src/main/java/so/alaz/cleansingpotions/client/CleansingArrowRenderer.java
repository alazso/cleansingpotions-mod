package so.alaz.cleansingpotions.client;

import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.resources.ResourceLocation;
import so.alaz.cleansingpotions.Constants;
import so.alaz.cleansingpotions.entity.CleansingArrowEntity;

public class CleansingArrowRenderer extends ArrowRenderer<CleansingArrowEntity, ArrowRenderState> {

    private static final ResourceLocation TEXTURE =
        ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "textures/entity/cleansing_arrow.png");

    public CleansingArrowRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ArrowRenderState createRenderState() {
        return new ArrowRenderState();
    }

    @Override
    protected ResourceLocation getTextureLocation(ArrowRenderState state) {
        return TEXTURE;
    }
}
