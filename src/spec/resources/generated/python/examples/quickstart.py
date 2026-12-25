import asyncio
import os

from petstore_client.client import Client


async def main() -> None:
    host = os.environ["SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL"]
    token = os.environ["SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"]
    with Client.with_token(host, token) as client:
        result = await client.documents.search_documents()
        print(result)


asyncio.run(main())
