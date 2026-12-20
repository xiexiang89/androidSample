package com.matt.blurTab;

import com.bumptech.glide.Glide;
import com.bumptech.glide.Registry;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.module.AppGlideModule;

import java.io.InputStream;

@GlideModule
public final class ApngGlideModule extends AppGlideModule {
    @Override
    public void registerComponents(
            android.content.Context context,
            Glide glide,
            Registry registry
    ) {
        super.registerComponents(context, glide, registry);
        registry.prepend(InputStream.class, byte[].class, new InputStreamByteArrayDecoder());
    }
}
