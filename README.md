# orderworkerms

Microsserviço que consome pedidos confirmados de uma fila **SQS**, busca os dados no **PostgreSQL** e os envia para a fila de entrega. Os testes de integração rodam o fluxo completo em contêineres, com **Testcontainers** e **LocalStack**, sem precisar de uma conta na AWS.

## Como funciona

```mermaid
flowchart LR
    A[order-confirmed-queue] --> C[OrderConsumer]
    C --> S[OrderProcessingService]
    S <--> D[(PostgreSQL)]
    S --> P[ShippingProducer]
    P --> B[shipping-queue]
```

1. Chega uma mensagem em `order-confirmed-queue`: `{"orderNumber":"9999"}`.
2. O serviço busca o pedido no banco pelo número.
3. O número e o e-mail do cliente vão para `shipping-queue`: `{"orderNumber":"9999","customerEmail":"ana@example.com"}`.
4. O pedido é marcado como notificado (`notified = true`).

Se o pedido não existe ou algo falha, o erro é registrado no log e a mensagem não é confirmada. O SQS a entrega de novo depois do tempo de visibilidade da fila.

## Tecnologias

| Componente | Versão |
|---|---|
| Java | 21 |
| Spring Boot (Web MVC, Data JPA) | 4.1.1 |
| Spring Cloud AWS (SQS) | 4.1.1 |
| PostgreSQL | imagem `postgres:latest` |
| LocalStack | 4.2.0 |
| Testcontainers | módulos PostgreSQL e LocalStack |

## Como rodar

Você precisa do **JDK 21**, com `JAVA_HOME` definido, e do **Docker** em execução. No Windows, use o Git Bash.

```bash
sh ./mvnw spring-boot:test-run
```

Esse comando sobe o PostgreSQL e o LocalStack, cria as duas filas e inicia a aplicação. As portas 4566 e 8080 precisam estar livres. Ao encerrar com `Ctrl+C`, os contêineres são removidos.

### Teste o fluxo

Em outro terminal, guarde os nomes dos contêineres:

```bash
AWS=$(docker ps -q --filter publish=4566)
DB=$(docker ps -q --filter ancestor=postgres:latest)
```

Crie um pedido e envie a mensagem de confirmação:

```bash
docker exec $DB psql -U test -d test -c "insert into orders (order_number, customer_email, notified) values ('9999', 'ana@example.com', false)"
docker exec $AWS awslocal sqs send-message --region sa-east-1 --queue-url order-confirmed-queue --message-body '{"orderNumber":"9999"}'
```

Veja a mensagem na fila de entrega e o pedido com `notified` igual a `t`:

```bash
docker exec $AWS awslocal sqs receive-message --region sa-east-1 --queue-url shipping-queue --wait-time-seconds 5
docker exec $DB psql -U test -d test -c "select * from orders"
```

## Testes

Com o Docker em execução:

```bash
sh ./mvnw test
```

| Cenário | Resultado esperado |
|---|---|
| Pedido existe | Os dados chegam em `shipping-queue` |
| Pedido existe | O pedido fica marcado como notificado no banco |
| Pedido não existe | Nada é publicado em `shipping-queue` |
| Aplicação inicia | O contexto do Spring sobe com o banco e as filas |

O processamento é assíncrono, então os testes usam o Awaitility para esperar o resultado, em vez de pausas fixas.

## Estrutura

```
src/main/java/tech/oliver/orderworkerms
├── consumer/     # Lê a fila de pedidos confirmados
├── service/      # Busca o pedido, publica e marca como notificado
├── producer/     # Envia para a fila de entrega
├── repository/   # Acesso ao PostgreSQL
├── entity/       # Tabela orders
└── dto/          # Formato das mensagens

src/test/java/tech/oliver/orderworkerms
├── ContainersConfig.java              # LocalStack e criação das filas
├── ServiceConnectionConfig.java       # PostgreSQL
├── TestOrderworkermsApplication.java  # Inicia a aplicação com os contêineres
└── consumer/OrderConsumerIntegrationTests.java  # Testes de integração
```

## Limitações

- **Mensagens repetidas:** o serviço não verifica se o pedido já foi notificado. Uma mensagem entregue duas vezes gera dois envios.
- **Sem fila de mensagens mortas (DLQ):** uma mensagem com erro permanente é tentada de novo até expirar na fila.
- **Banco recriado:** `spring.jpa.hibernate.ddl-auto=create` apaga e recria a tabela a cada início. Mude esse valor antes de usar um banco com dados reais.
