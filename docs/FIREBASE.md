# Ativar o login com Google (Firebase)

O código do app já está pronto. Falta criar o projeto no Firebase, que é gratuito no plano Spark, e colocar o arquivo `google-services.json` no repositório.

## 1. Criar o projeto
1. Acesse https://console.firebase.google.com › **Adicionar projeto** › nome `MangaQ`. O Google Analytics é opcional.

## 2. Registrar o app Android
1. No projeto, clique em **Adicionar app › Android**.
2. **Nome do pacote:** `br.com.mangaq`
3. **SHA-1** (da chave de testes `android/keystore/mangaq-test.jks`):
   ```
   7C:2A:E0:4D:35:6A:19:6C:36:D9:48:7A:99:B3:22:24:5A:F3:DE:F8
   ```
4. Em **Configurações do projeto › Seus apps**, adicione também o **SHA-256**:
   ```
   F8:8A:9D:F5:50:AA:39:F8:DB:EF:52:8A:28:4B:9A:1C:07:8D:00:88:6E:C5:AB:86:8E:9A:0E:A9:87:1F:5F:61
   ```
5. Baixe o **`google-services.json`**.

## 3. Ligar o login com Google
- Vá em **Authentication › Começar › Método de login › Google › Ativar**.
- Escolha um e-mail de suporte e salve.

## 4. Criar o banco (Firestore)
1. Vá em **Firestore Database › Criar banco de dados**.
2. Escolha a região `southamerica-east1` (São Paulo) e o **modo de produção**.
3. Em **Regras**, cole o conteúdo de [`firestore.rules`](../firestore.rules) e publique. Com essas regras, cada usuário só acessa os próprios dados.

## 5. Colocar o arquivo no projeto
- Copie o `google-services.json` para **`android/app/google-services.json`** e faça commit.
- Esse arquivo não é secreto: a chave dele só funciona para este pacote e esta assinatura.
- Sem o arquivo, o app compila normalmente e o perfil funciona só no aparelho.

## O que fica salvo na nuvem (`users/{uid}`)
- **Perfil:** nick, descrição, foto (256 px) e as 4 favoritas.
- **Leitura:** histórico ("Continuar lendo"), capítulos lidos e obras da biblioteca.

Ao entrar em outro aparelho, os dados se juntam: vale o progresso mais recente de cada obra, e os capítulos lidos e os favoritos são somados.
