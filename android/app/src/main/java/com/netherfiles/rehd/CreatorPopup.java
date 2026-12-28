package com.netherfiles.rehd;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

/**
 * vc5: popup "Siga o criador" saiu da tela (launcher Mansion com
 * design identico, sem popup por cima). Sobrou so o que o card Dev
 * do launcher nativo reserva usa: URLs e foto do canal se houver
 * asset (creator_youtube.jpg saiu do APK pra caber no limite de
 * link; sem asset, foto nula e o card segue sem imagem).
 */
final class CreatorPopup {
    static final String YOUTUBE_URL = "https://youtube.com/@73suave";
    static final String INSTAGRAM_URL =
            "https://www.instagram.com/73suave_/";

    private CreatorPopup() {
    }

    static Bitmap channelPhoto(Context context) {
        for (String name : new String[]{"creator_youtube.jpg",
                "creator_youtube.png"}) {
            try (java.io.InputStream in =
                         context.getAssets().open(name)) {
                Bitmap bitmap = BitmapFactory.decodeStream(in);
                if (bitmap != null) return bitmap;
            } catch (Exception ignored) {
            }
        }
        return null;
    }
}
