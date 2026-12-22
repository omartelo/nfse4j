package io.github.omartelo.nfse4j.core;

import java.util.regex.Pattern;

/** Formato da chave de acesso da NFS-e. */
public final class ChaveAcesso {

    // TSChaveNFSe do XSD oficial v1.02 (NT 009/2026): letras maiusculas so na inscricao federal (CNPJ) e no
    // codigo aleatorio. A chave anterior, so com digitos, tambem casa.
    public static final Pattern PATTERN = Pattern.compile("[0-9]{9}[0-9A-Z]{14}[0-9]{22}[0-9A-Z]{4}[0-9]");

    private ChaveAcesso() {
    }
}
