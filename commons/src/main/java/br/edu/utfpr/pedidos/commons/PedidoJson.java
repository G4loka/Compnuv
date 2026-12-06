package br.edu.utfpr.pedidos.commons;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

public final class PedidoJson {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private PedidoJson() {
    }

    public static String toJson(Pedido pedido) {
        return GSON.toJson(pedido);
    }

    public static Pedido fromJson(String json) {
        try {
            Pedido pedido = GSON.fromJson(json, Pedido.class);
            if (pedido == null) {
                throw new PayloadInvalidoException("corpo da mensagem vazio");
            }
            pedido.validar();
            return pedido;
        } catch (JsonParseException e) {
            throw new PayloadInvalidoException("corpo da mensagem nao e um JSON de pedido valido", e);
        }
    }
}
