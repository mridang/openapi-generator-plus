# frozen_string_literal: true

require 'test_helper'

# Guards the claims the README makes about the SDK's own API.
describe 'README' do
  parallelize_me!

  def readme
    File.read(File.join(File.expand_path('..', File.dirname(__FILE__)), 'README.md'))
  end

  # bhv: options044
  it 'the README names the builder setter that rejects a SOCKS proxy' do
    _(readme).must_include '`TransportOptions.builder.proxy(url)` accepts only `http://` and `https://` URLs.'
    _(readme).wont_include 'TransportOptions.proxy()'
  end

  # bhv: metadata001
  it 'the README carries an API information section with the spec metadata' do
    _(readme).must_include "\n## API information\n"
    ['`offset`', '`page`', '`has_more`', '`next_url`'].each { |name| _(readme).must_include name }
  end

  # bhv: metadata040
  it 'the Makefile has the target names that every SDK shares' do
    makefile = File.read(File.expand_path('../Makefile', __dir__.to_s))
    %w[install build test lint format analyze docs clean].each { |target| _(makefile).must_include "\n#{target}:" }
  end

  # bhv: langruby068
  it 'the README documents the schema constraints and uniqueItems ordering' do
    _(readme).must_include '### Schema constraints'
    _(readme).must_include '`pattern`, `minLength`, `maxLength`, `minimum`, `maximum`,'
    _(readme).must_include 'A `uniqueItems` array is held in a `Set`'
  end

  # bhv: langruby069
  it 'the README makes no claim about how other SDKs handle a discriminator with no match' do
    _(readme).must_include 'raises'
    _(readme).wont_include 'This matches Python'
  end

  # bhv: langruby070
  it 'the README lists unsupported features and states the order of a uniqueItems array' do
    ['### XML bodies and `nodeType`', '### Link Objects', '### Mutual TLS security schemes'].each do |heading|
      _(readme).must_include heading
    end
    _(readme.split.join(' ')).must_include 'strings in code point order and numbers in numeric order'
    _(readme).must_include '## Development'
  end

  # bhv: langruby071
  it 'the README documents the retry option and does not say requests are never retried' do
    _(readme).must_include '### Automatic retries'
    _(readme).must_include 'max_retries(n)'
    _(readme).wont_include 'never retries'
  end

  # bhv: langruby072
  it 'the README documents per call options error request context and design notes' do
    ['### Per-call options', '### Errors', '`request_path`', '### Response compression', '### Logging',
     '### Streaming', '### Versioning', '### Credentials', '### Optional and nullable',
     '### Unknown enum values and discriminators', '### Response headers', '`get_fields(name)`',
     '### Configuration and transport options'].each do |text|
      _(readme).must_include text
    end
  end

  # bhv: readme001
  it 'the README names the environment variable of every credential' do
    _(readme).must_include '| `adminBasic` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME` |'
    _(readme).must_include '| `adminBasic` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD` |'
    _(readme).must_include '| `adoptionAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `adoptionAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET` |'
    _(readme).must_include '| `adoptionAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI` |'
    _(readme).must_include '| `adoptionClientAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `adoptionClientAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET` |'
    _(readme).must_include '| `apiKeyHeader` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY` |'
    _(readme).must_include '| `apiKeyQuery` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY` |'
    _(readme).must_include '| `api_key` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY` |'
    _(readme).must_include '| `archiveDigest` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME` |'
    _(readme).must_include '| `archiveDigest` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD` |'
    _(readme).must_include '| `browserAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `deviceAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `internalApiKey` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY` |'
    _(readme).must_include '| `legacyAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `legacyAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET` |'
    _(readme).must_include '| `legacyAuth` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME` |'
    _(readme).must_include '| `legacyAuth` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD` |'
    _(readme).must_include '| `machineAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `machineAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET` |'
    _(readme).must_include '| `partnerAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `partnerAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET` |'
    _(readme).must_include '| `petStoreBasic` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME` |'
    _(readme).must_include '| `petStoreBasic` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD` |'
    _(readme).must_include '| `petStoreBearer` | `TOKEN` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN` |'
    _(readme).must_include '| `pkceAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `pkceAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET` |'
    _(readme).must_include '| `pkceAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI` |'
    _(readme).must_include '| `serviceToken` | `TOKEN` | `SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN` |'
    _(readme).must_include '| `sessionCookie` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY` |'
    _(readme).must_include '| `ssoAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `ssoAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET` |'
    _(readme).must_include '| `ssoAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI` |'
    _(readme).must_include '| `userAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID` |'
    _(readme).must_include '| `userAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET` |'
    _(readme).must_include '| `userAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI` |'
    _(readme).must_include 'an empty variable counts as unset'
    _(readme).must_include 'Every operation takes an optional Options object'
  end

  # bhv: langruby074
  it 'the README documents the credential per security scheme closing the client and cookie' do
    _(readme).must_include '### Credentials per security scheme'
    _(readme).must_include '`pet_store_basic:`'
    _(readme).must_include '`admin_basic:`'
    _(readme).must_include '`archive_digest:`'
    _(readme).must_include '`pet_store_bearer:`'
    _(readme).must_include '`service_token:`'
    _(readme).must_include '`api_key_header:`'
    _(readme).must_include '`internal_api_key:`'
    _(readme).must_include '`api_key_query:`'
    _(readme).must_include '`session_cookie:`'
    _(readme).must_include '`api_key:`'
    _(readme).must_include '`machine_auth:`'
    _(readme).must_include '`legacy_auth:`'
    _(readme).must_include '`user_auth:`'
    _(readme).must_include '`browser_auth:`'
    _(readme).must_include '`device_auth:`'
    _(readme).must_include '`adoption_auth:`'
    _(readme).must_include '`pkce_auth:`'
    _(readme).must_include '`adoption_client_auth:`'
    _(readme).must_include '`sso_auth:`'
    _(readme).must_include '`partner_auth:`'
    _(readme).must_include 'there is no per-call override'
    _(readme).must_include '### Closing the client'
    _(readme).must_include 'A call already in flight finishes'
    _(readme).must_include '### Cookie parameters'
    _(readme).must_include 'RFC 6265 cookie-octet'
  end

  # bhv: mocking009
  it 'the README has a Testing your code section that names the interfaces and shows a fake' do
    start = readme.index("\n### Testing your code\n")
    _(start).wont_be_nil
    finish = readme.index("\n### ", start.to_i + 4)
    section = readme[start.to_i...(finish || readme.length)].to_s
    _(section).must_include '_AdoptionsApiInterface'
    _(section).must_include '_PetstoreInterface'
  end

  def root_file(name)
    File.read(File.join(File.expand_path('..', File.dirname(__FILE__)), name))
  end

  def ruby_fences(text)
    text.scan(/^```(ruby[^\n]*)\n(.*?)^```/m)
  end

  def quickstart
    root_file('examples/quickstart.rb')
  end

  # bhv: examples001
  it 'a generated SDK ships a quickstart example that builds a client and calls one operation' do
    _(quickstart).must_include "require 'petstore_client'"
    _(quickstart).must_include 'Petstore::Client::Petstore.with_token(host, token)'
    _(quickstart).must_include 'client.documents.search_documents'
    _(quickstart).must_include 'client.close'
  end

  # bhv: examples002
  it 'the quickstart reads the host and token from the environment and holds no literal credential' do
    %w[SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN].each do |name|
      _(quickstart).must_include "ENV.fetch('#{name}')"
      _(readme).must_include name
    end
    _(quickstart).wont_include 'your-token'
  end

  # bhv: examples003
  it 'the README usage fence and the quickstart hold the same statements line for line' do
    usage = readme.split("\n## Usage\n", 2).last.to_s.split("\n## ", 2).first.to_s
    fence = ruby_fences(usage).first
    _(fence).wont_be_nil
    position = 0
    fence.last.each_line do |line|
      stripped = line.strip
      next if stripped.empty? || stripped.start_with?('require ')

      found = quickstart.index(stripped, position)
      _(found).wont_be_nil stripped
      position = found + stripped.length
    end
  end

  # bhv: examples004
  it 'every fence in the README and SKILLS tagged with the SDK language declares its kind' do
    %w[README.md SKILLS.md].each do |name|
      ruby_fences(root_file(name)).map(&:first).each do |info|
        _(['ruby file', 'ruby statements']).must_include info, name
      end
    end
  end

  # bhv: examples005
  it 'no fence tagged with the SDK language holds a placeholder line' do
    %w[README.md SKILLS.md].each do |name|
      ruby_fences(root_file(name)).map(&:last).each do |body|
        body.each_line do |line|
          stripped = line.strip
          _(['...', '# ...']).wont_include stripped, name
          _(stripped).wont_match(/\A<\w+>\z/, name)
          _(stripped).wont_match(/<[A-Z]\w*>/, name)
        end
      end
    end
  end

  # bhv: examples006
  it 'the SDK makefile has an examples target that builds every file under examples' do
    makefile = root_file('Makefile')
    _(makefile).must_include "\nexamples: install\n"
    _(makefile).must_include "\nexamples-run: examples\n"
    _(makefile).must_include "find examples -name '*.rb'"
  end

  # bhv: examples007
  it 'the reference has every operation and a call of each one that is not deprecated' do
    operations = root_file('README.md').scan(/^\| `\w+` \| `[A-Z]+ /)
    sections = root_file('REFERENCE.md').split("\n### ").drop(1)
    _(sections.size).must_equal operations.size
    sections.each do |section|
      _(section.include?("\n```ruby file\n")).must_equal !section.include?("\nDeprecated: ")
    end
  end
end
