# frozen_string_literal: true

require 'test_helper'

# Guards that the SKILLS.md examples can be run as written.
describe 'SKILLS' do
  parallelize_me!

  def error_handling_example
    skills = File.read(File.join(File.expand_path('..', File.dirname(__FILE__)), 'SKILLS.md'))
    section = skills.split('## Error Handling', 2).last.to_s
    section.match(/```ruby file\n(.*?)```/m)&.captures&.first.to_s
  end

  # bhv: langruby080
  it 'the skills document defines the error handling example as a method taking the operation' do
    _(error_handling_example).must_include 'def create_adoption_or_report(client'
    _(error_handling_example).must_include '  client.adoptions.create_adoption('
  end

  # bhv: langruby081
  it 'the Error Handling example in the skills document leaves no undefined variable' do
    _(error_handling_example).wont_include '(request)'
  end

  # bhv: skills001
  it 'the skills guide names the root error and the error types that are siblings of the API error' do
    skills = File.read(File.join(File.expand_path('..', File.dirname(__FILE__)), 'SKILLS.md'))
    section = skills.split('## Error Handling', 2).last.to_s.split('## Configuration', 2).first.to_s
    %w[SerializationException OAuth2ServerException OAuth2TokenException].each do |name|
      _(section).must_include "`#{name}`"
    end
    _(section).must_include '::Petstore::Client::Errors::OpenAPIException'
  end

  # bhv: langruby082
  it 'the error handling example in the skills document rescues the root error type' do
    _(error_handling_example).must_include 'rescue Petstore::Client::Errors::SerializationException => e'
    _(error_handling_example).must_include 'rescue ::Petstore::Client::Errors::OpenAPIException => e'
  end

  # bhv: skills002
  it 'the skills guide documents the retries in its configuration section' do
    skills = File.read(File.join(File.expand_path('..', File.dirname(__FILE__)), 'SKILLS.md'))
    section = skills.split('## Configuration', 2).last.to_s
    _(section).must_include '### Retries'
    _(section).must_include 'max_retries(0)'
    _(section).must_include '`Retry-After`'
    ['`offset`', '`page`', '`has_more`', '`next_url`'].each { |name| _(skills).must_include name }
  end

  # bhv: langruby083
  it 'the skills document lists transport subsections in canonical order' do
    skills = File.read(File.join(File.expand_path('..', File.dirname(__FILE__)), 'SKILLS.md'))
    section = skills.split('## Configuration', 2).last.to_s.split('## API Methods', 2).first.to_s
    headings = section.scan(/^### (.+)$/).flatten
    wanted = ['Custom Transport Options', 'Custom HTTP client', 'Retries', 'Cancellation']
    _(headings.select { |heading| wanted.include?(heading) }).must_equal wanted
  end

  # bhv: langruby084
  it 'the Error Handling example in the skills document parses' do
    _(RubyVM::InstructionSequence.compile(error_handling_example)).wont_be_nil
  end

  # bhv: langruby085
  it 'the skills document names the environment variable of every credential and option' do
    skills = File.read(File.join(File.expand_path('..', File.dirname(__FILE__)), 'SKILLS.md'))
    _(skills).must_include '| `adminBasic` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME` |'
    _(skills).must_include '| `adminBasic` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD` |'
    _(skills).must_include '| `adoptionAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `adoptionAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET` |'
    _(skills).must_include '| `adoptionAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI` |'
    _(skills).must_include '| `adoptionClientAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `adoptionClientAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET` |'
    _(skills).must_include '| `apiKeyHeader` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY` |'
    _(skills).must_include '| `apiKeyQuery` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY` |'
    _(skills).must_include '| `api_key` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY` |'
    _(skills).must_include '| `archiveDigest` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME` |'
    _(skills).must_include '| `archiveDigest` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD` |'
    _(skills).must_include '| `browserAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `deviceAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `internalApiKey` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY` |'
    _(skills).must_include '| `legacyAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `legacyAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET` |'
    _(skills).must_include '| `legacyAuth` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME` |'
    _(skills).must_include '| `legacyAuth` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD` |'
    _(skills).must_include '| `machineAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `machineAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET` |'
    _(skills).must_include '| `partnerAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `partnerAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET` |'
    _(skills).must_include '| `petStoreBasic` | `USERNAME` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME` |'
    _(skills).must_include '| `petStoreBasic` | `PASSWORD` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD` |'
    _(skills).must_include '| `petStoreBearer` | `TOKEN` | `SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN` |'
    _(skills).must_include '| `pkceAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `pkceAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET` |'
    _(skills).must_include '| `pkceAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI` |'
    _(skills).must_include '| `serviceToken` | `TOKEN` | `SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN` |'
    _(skills).must_include '| `sessionCookie` | `API_KEY` | `SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY` |'
    _(skills).must_include '| `ssoAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `ssoAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET` |'
    _(skills).must_include '| `ssoAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI` |'
    _(skills).must_include '| `userAuth` | `CLIENT_ID` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID` |'
    _(skills).must_include '| `userAuth` | `CLIENT_SECRET` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET` |'
    _(skills).must_include '| `userAuth` | `REDIRECT_URI` | `SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI` |'
    _(skills).must_include '### Credentials from the environment'
    _(skills).must_include '### Per-call options'
  end

  # bhv: langruby086
  it 'the skills document documents credentials per security scheme closing the client and cookies' do
    skills = File.read(File.join(File.expand_path('..', File.dirname(__FILE__)), 'SKILLS.md'))
    _(skills).must_include '### Credentials per security scheme'
    _(skills).must_include '`pet_store_basic:`'
    _(skills).must_include '`admin_basic:`'
    _(skills).must_include '`archive_digest:`'
    _(skills).must_include '`pet_store_bearer:`'
    _(skills).must_include '`service_token:`'
    _(skills).must_include '`api_key_header:`'
    _(skills).must_include '`internal_api_key:`'
    _(skills).must_include '`api_key_query:`'
    _(skills).must_include '`session_cookie:`'
    _(skills).must_include '`api_key:`'
    _(skills).must_include '`machine_auth:`'
    _(skills).must_include '`legacy_auth:`'
    _(skills).must_include '`user_auth:`'
    _(skills).must_include '`browser_auth:`'
    _(skills).must_include '`device_auth:`'
    _(skills).must_include '`adoption_auth:`'
    _(skills).must_include '`pkce_auth:`'
    _(skills).must_include '`adoption_client_auth:`'
    _(skills).must_include '`sso_auth:`'
    _(skills).must_include '`partner_auth:`'
    _(skills).must_include 'there is no per-call override'
    _(skills).must_include '### Closing the client'
    _(skills).must_include 'a request already in flight finishes'
    _(skills).must_include '### Cookie parameters'
    _(skills).must_include 'RFC 6265 cookie-octet'
  end
end
