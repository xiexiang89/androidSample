package com.matt.blurTab;

import androidx.annotation.NonNull;

import com.bumptech.glide.load.Options;
import com.bumptech.glide.load.ResourceDecoder;
import com.bumptech.glide.load.engine.Resource;
import com.bumptech.glide.load.resource.SimpleResource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class InputStreamByteArrayDecoder implements ResourceDecoder<InputStream, byte[]> {
    @Override
    public boolean handles(@NonNull InputStream source, @NonNull Options options) {
        return true;
    }

    @NonNull
    @Override
    public Resource<byte[]> decode(
            @NonNull InputStream source,
            int width,
            int height,
            @NonNull Options options
    ) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        int count;
        while ((count = source.read(buffer)) != -1) {
            output.write(buffer, 0, count);
        }
        return new SimpleResource<>(output.toByteArray());
    }
}
