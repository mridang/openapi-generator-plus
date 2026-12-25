# frozen_string_literal: true

require 'test_helper'

describe Petstore::Client::Configuration do
  # bhv: config005
  it 'a configuration built with no settings has the documented defaults' do
    config = Petstore::Client::Configuration.builder.build

    _(config.base_url).must_equal('/api/v3')
    _(config.default_headers).must_equal({})
  end

  # bhv: config007
  it 'builder returns configuration builder instance' do
    builder = Petstore::Client::Configuration.builder

    _(builder).must_be_instance_of(Petstore::Client::Configuration::Builder)
  end

  # bhv: config026
  it 'a configuration built through the builder returns the base URL set on the builder' do
    config = Petstore::Client::Configuration.builder
      .base_url('https://custom.example.com')
      .build

    _(config.base_url).must_equal('https://custom.example.com')
  end

  # bhv: config011
  it 'the base URL that is set is read back' do
    config = Petstore::Client::Configuration.builder
      .base_url('https://custom.example.com')
      .build

    _(config.base_url).must_equal('https://custom.example.com')
  end

  # bhv: config013
  it 'builder sets single default header' do
    config = Petstore::Client::Configuration.builder
      .default_header('Authorization', 'Bearer token123')
      .build

    _(config.default_headers).must_equal({ 'Authorization' => 'Bearer token123' })
  end

  # bhv: config012
  it 'builder sets multiple default headers' do
    config = Petstore::Client::Configuration.builder
      .default_headers({
                         'Authorization' => 'Bearer token123',
                         'X-Custom' => 'value'
                       })
      .build

    _(config.default_headers).must_equal({
                                           'Authorization' => 'Bearer token123',
                                           'X-Custom' => 'value'
                                         })
  end

  # bhv: config002
  it 'builder accumulates headers' do
    config = Petstore::Client::Configuration.builder
      .default_header('X-First', 'one')
      .default_header('X-Second', 'two')
      .default_headers({ 'X-Third' => 'three' })
      .build

    _(config.default_headers.size).must_equal(3)
    _(config.default_headers['X-First']).must_equal('one')
    _(config.default_headers['X-Second']).must_equal('two')
    _(config.default_headers['X-Third']).must_equal('three')
  end

  # bhv: config010
  it 'builder sets all fields' do
    config = Petstore::Client::Configuration.builder
      .base_url('https://api.example.com')
      .default_header('Authorization', 'Bearer token')
      .default_headers({ 'X-Custom' => 'value' })
      .build

    _(config.base_url).must_equal('https://api.example.com')
    _(config.default_headers).must_equal({
                                           'Authorization' => 'Bearer token',
                                           'X-Custom' => 'value'
                                         })
  end

  # bhv: config008
  it 'builder server resolves url' do
    server = Petstore::Client::ServerConfiguration.new(
      url_template: 'https://{env}.example.com/api/{version}',
      description: 'Test server',
      variables: {
        'env' => Petstore::Client::ServerVariable.new(
          default_value: 'api',
          enum_values: %w[api staging]
        ),
        'version' => Petstore::Client::ServerVariable.new(
          default_value: 'v3',
          enum_values: %w[v2 v3]
        )
      }
    )

    config = Petstore::Client::Configuration.builder
      .server(server)
      .build

    _(config.base_url).must_equal('https://api.example.com/api/v3')
  end

  # bhv: config009
  it 'builder server with variable overrides' do
    server = Petstore::Client::ServerConfiguration.new(
      url_template: 'https://{env}.example.com/api/{version}',
      variables: {
        'env' => Petstore::Client::ServerVariable.new(
          default_value: 'api',
          enum_values: %w[api staging]
        ),
        'version' => Petstore::Client::ServerVariable.new(
          default_value: 'v3',
          enum_values: %w[v2 v3]
        )
      }
    )

    config = Petstore::Client::Configuration.builder
      .server(server, { 'env' => 'staging', 'version' => 'v2' })
      .build

    _(config.base_url).must_equal('https://staging.example.com/api/v2')
  end

  # bhv: config016
  it 'a server variable value outside its enum is refused' do
    server = Petstore::Client::ServerConfiguration.new(
      url_template: 'https://{env}.example.com',
      variables: {
        'env' => Petstore::Client::ServerVariable.new(
          default_value: 'api',
          enum_values: %w[api staging]
        )
      }
    )

    _(proc {
      Petstore::Client::Configuration.builder
        .server(server, { 'env' => 'invalid' })
        .build
    }).must_raise(ArgumentError)
  end

  # bhv: config001
  it 'a base URL set on the builder takes precedence over a chosen server' do
    server = Petstore::Client::ServerConfiguration.new(
      url_template: 'https://api.example.com'
    )

    config = Petstore::Client::Configuration.builder
      .server(server)
      .base_url('https://override.example.com')
      .build

    _(config.base_url).must_equal('https://override.example.com')
  end

  # bhv: config014
  it 'default configuration is stateless' do
    config = Petstore::Client::Configuration.default_configuration

    _(config).must_be_instance_of(Petstore::Client::Configuration)
    _(config.base_url).must_equal('/api/v3')
  end

  # bhv: config023
  it 'repeated calls to the default configuration factory return the same base URL' do
    # There is no settable process-wide default: every call builds a new
    # Configuration, so nothing one caller does can change what another gets.
    first = Petstore::Client::Configuration.default_configuration
    second = Petstore::Client::Configuration.default_configuration

    _(first).wont_be_same_as(second)
    _(first.base_url).must_equal(second.base_url)
  end

  # bhv: config024
  it 'no process wide default configuration exists so each lookup returns a fresh configuration' do
    _(Petstore::Client::Configuration).wont_respond_to(:default)
    _(Petstore::Client::Configuration).wont_respond_to(:default=)
  end

  # bhv: misc276
  it 'the default configuration and builder both use the base URL declared in the specification' do
    _(Petstore::Client::Configuration.default_configuration.base_url).must_equal('/api/v3')
    _(Petstore::Client::Configuration.builder.build.base_url).must_equal('/api/v3')
  end

  # bhv: misc277
  it 'each call to the default configuration returns a distinct configuration object' do
    first = Petstore::Client::Configuration.default_configuration
    second = Petstore::Client::Configuration.default_configuration

    _(first).wont_be_same_as(second)
  end

  # bhv: misc279
  it 'changing the headers returned from a configuration does not change the headers it holds' do
    config = Petstore::Client::Configuration.builder.default_header('X-Trace', 'trace-1').build
    copy = config.default_headers.dup
    copy['X-New'] = 'x'

    _(config.default_headers).must_equal({ 'X-Trace' => 'trace-1' })
  end

  # bhv: config018
  it 'a default constructed or built configuration uses the base URL from the spec' do
    _(Petstore::Client::Configuration.default_configuration.base_url).must_equal('/api/v3')
    _(Petstore::Client::Configuration.builder.build.base_url).must_equal('/api/v3')
  end

  # bhv: config019
  it 'the default configuration factory returns the spec base URL' do
    config = Petstore::Client::Configuration.default_configuration

    _(config.base_url).must_equal('/api/v3')
    _(config.default_headers).must_equal({})
  end

  # bhv: config020
  it 'a configuration builder chain sets the base URL and default headers in one configuration' do
    config = Petstore::Client::Configuration.builder
      .base_url('https://example.com')
      .default_header('X-Trace', 'trace-1')
      .default_headers({ 'X-Region' => 'eu' })
      .build

    _(config.base_url).must_equal('https://example.com')
    _(config.default_headers).must_equal({ 'X-Trace' => 'trace-1', 'X-Region' => 'eu' })
  end

  # bhv: config021
  it 'a server URL template resolves its variables to their defaults' do
    server = Petstore::Client::ServerConfiguration.new(
      url_template: 'https://{env}.example.com/api/{version}',
      description: 'Test server',
      variables: {
        'env' => Petstore::Client::ServerVariable.new(
          default_value: 'api',
          enum_values: %w[api staging]
        ),
        'version' => Petstore::Client::ServerVariable.new(
          default_value: 'v3',
          enum_values: %w[v2 v3]
        )
      }
    )

    _(server.url({})).must_equal('https://api.example.com/api/v3')
  end

  # bhv: config022
  it 'mutating the returned default headers does not change the configuration' do
    config = Petstore::Client::Configuration.builder
      .default_header('X-Trace', 'trace-1')
      .build
    headers = config.default_headers

    _(-> { headers['X-New'] = 'x' }).must_raise FrozenError
    _(config.default_headers).must_equal({ 'X-Trace' => 'trace-1' })
  end

  # bhv: config006
  it 'builder produces independent instances' do
    builder = Petstore::Client::Configuration.builder
      .base_url('https://example.com')
    first = builder.build
    second = builder.build

    _(first).wont_be_same_as(second)
    _(first.base_url).must_equal(second.base_url)
  end

  # bhv: config017
  it 'a built configuration cannot be modified' do
    config = Petstore::Client::Configuration.builder
      .default_header('X-Key', 'value')
      .build

    _(config).must_be(:frozen?)
    _(config.default_headers).must_be(:frozen?)
  end

  # bhv: config003
  it 'every builder setter returns the same builder so calls chain' do
    builder = Petstore::Client::Configuration.builder

    _(builder.base_url('https://example.com')).must_be_same_as(builder)
    _(builder.default_header('X-Key', 'value')).must_be_same_as(builder)
    _(builder.default_headers({ 'X-Other' => 'val' })).must_be_same_as(builder)

    server = Petstore::Client::ServerConfiguration.new(url_template: 'https://example.com')
    _(builder.server(server)).must_be_same_as(builder)
  end

  # bhv: config015
  it 'inspect masks sensitive default headers' do
    config = Petstore::Client::Configuration.builder
                                          .default_header('Authorization', 'Bearer abc')
                                          .default_header('Cookie', 'sid=1')
                                          .default_header('X-Api-Key', 'k1')
                                          .default_header('X-Trace', 'visible')
                                          .build
    [config.inspect, config.to_s].each do |text|
      %w[abc sid=1 k1].each { |secret| _(text).wont_include secret }
      _(text).must_include 'visible'
    end
  end

  # bhv: config004
  it 'builder merges single and bulk headers' do
    config = Petstore::Client::Configuration.builder
      .default_headers({ 'X-Bulk' => 'bulk' })
      .default_header('X-Single', 'single')
      .build

    _(config.default_headers).must_equal({ 'X-Bulk' => 'bulk', 'X-Single' => 'single' })
  end

  # bhv: langruby028
  it 'a client has no call hook by default' do
    _(Petstore::Client::Configuration.builder.build.call_hook).must_be_nil
    _(Petstore::Client::Configuration.default_configuration.call_hook).must_be_nil
  end

  # bhv: langruby029
  it 'the call hook builder sets the hook and returns the builder' do
    hook = RecordingCallHook.new
    builder = Petstore::Client::Configuration.builder

    _(builder.call_hook(hook)).must_be_same_as(builder)
    _(builder.build.call_hook).must_be_same_as(hook)
  end

  # bhv: langruby030
  it 'the call hook builder removes the hook when given null' do
    config = Petstore::Client::Configuration.builder.call_hook(RecordingCallHook.new).call_hook(nil).build

    _(config.call_hook).must_be_nil
  end

  # bhv: langruby031
  it 'the call hook builder rejects a hook that cannot start a call' do
    error = _ { Petstore::Client::Configuration.builder.call_hook(Object.new) }.must_raise ArgumentError

    _(error.message).must_equal 'call_hook must respond to start'
  end

  # bhv: hooks022
  it 'the string form of a configuration does not print the call hook' do
    hook = RecordingCallHook.new('secret-hook-name')
    config = Petstore::Client::Configuration.builder.call_hook(hook).build

    _(config.inspect).wont_include 'secret-hook-name'
    _(config.inspect).wont_include 'RecordingCallHook'
  end

  # bhv: options1103
  it 'the text form of a configuration masks a default query parameter whose name is sensitive' do
    config = Petstore::Client::Configuration.builder
      .default_query_params({ 'tenant' => 'shown-value', 'api_key' => 'hidden-value' })
      .build
    [config.inspect, config.to_s].each do |text|
      _(text).must_include 'shown-value'
      _(text).wont_include 'hidden-value'
    end
  end

  # bhv: misc136
  it 'the configurations debug text shows the base URL and the non sensitive default headers' do
    config = Petstore::Client::Configuration.builder
      .base_url('http://api.example.com')
      .default_header('X-Public', 'shown')
      .default_header('Authorization', 'Bearer secret-token')
      .build
    text = config.inspect
    _(text).must_include 'http://api.example.com'
    _(text).must_include 'X-Public'
    _(text).wont_include 'secret-token'
  end
end
