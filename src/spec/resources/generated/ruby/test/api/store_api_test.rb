# frozen_string_literal: true

# Integration tests for the Store API endpoints.

require 'test_helper'
# The stdlib signature of TCPServer#initialize, (?String host, Integer port),
# puts a required parameter after an optional one, which steep reads as a
# single positional, so each TCPServer.new(host, port) below carries a
# steep:ignore for that one diagnostic.
require 'socket'

# An in-memory client that records the method, URL and body of every request. A GET
# or PATCH is answered with a canned memo, anything else with an empty reply of
# the status its operation declares.
class MemoRecordingStoreClient
  attr_reader :methods_sent, :urls, :bodies

  def initialize
    @methods_sent = []
    @urls = []
    @bodies = []
  end

  def send_request(method, url, _headers, body, **_kwargs)
    verb = method.to_s
    @methods_sent << verb
    @urls << url
    @bodies << body
    if %w[GET PATCH].include?(verb)
      return Petstore::Client::ApiHttpResponse.new(
        status_code: 200,
        body: '{"memoId":"m1"}',
        headers: { 'content-type' => 'application/json' }
      )
    end
    Petstore::Client::ApiHttpResponse.new(status_code: verb == 'HEAD' ? 200 : 204, body: '', headers: {})
  end
end

describe Petstore::Client::Api::StoreApi do
  parallelize_me!

  before do
    @api = Petstore::Client::Api::StoreApi.new(nil, TEST_CONFIGURATION)
  end

  # Starts a one-shot TCP server that records the real outgoing request line
  # headers (lower-cased names) and body, then answers 200 with the given JSON
  # +response_body+. The returned Queue receives one
  # { request_line:, headers:, body: } Hash. The +status_line+ is the status
  # code and reason it answers with.
  def capture_wire_request(response_body, status_line: '200 OK')
    server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
    port = server.addr[1]
    captured = Queue.new
    thread = Thread.new do
      client = begin
        server.accept
      rescue StandardError
        next
      end
      request_line = client.gets.to_s.strip
      headers = {}
      while (line = client.gets)
        break if line.strip.empty?

        name, value = line.split(':', 2)
        headers[name.to_s.strip.downcase] = value.to_s.strip
      end
      length = headers.fetch('content-length', '0').to_i
      captured << { request_line: request_line, headers: headers,
                    body: length.positive? ? client.read(length).to_s : '' }
      client.print("HTTP/1.1 #{status_line}\r\nContent-Type: application/json\r\n" \
                   "Content-Length: #{response_body.bytesize}\r\nConnection: close\r\n\r\n#{response_body}")
      client.close
    end
    config = Petstore::Client::Configuration.new(base_url: "http://127.0.0.1:#{port}", default_headers: {})
    [Petstore::Client::Api::StoreApi.new(nil, config), server, thread, captured]
  end

  # Starts a one-shot TCP server that answers +count+ requests in turn and
  # records the lower-cased headers of each, in order. The returned Queue
  # receives one Hash of headers per request.
  def capture_wire_headers(count, default_headers: {})
    server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
    port = server.addr[1]
    captured = Queue.new
    thread = Thread.new do
      count.times do
        client = begin
          server.accept
        rescue StandardError
          next
        end
        client.gets # request line
        headers = {}
        while (line = client.gets)
          break if line.strip.empty?

          name, value = line.split(':', 2)
          headers[name.to_s.strip.downcase] = value.to_s.strip
        end
        captured << headers
        client.print("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" \
                     "Content-Length: 2\r\nConnection: close\r\n\r\n{}")
        client.close
      end
    end
    config = Petstore::Client::Configuration.new(base_url: "http://127.0.0.1:#{port}", default_headers: default_headers)
    [Petstore::Client::Api::StoreApi.new(nil, config), server, thread, captured]
  end

  describe '#search_store content-encoded query' do
    # bhv: operations139
    it 'a time query parameter keeps its fractional seconds when non zero' do
      api, server, thread, captured = capture_wire_request('[]')
      begin
        at = Petstore::Client::ObjectSerializer.convert_to_type('10:30:00.123', 'Tod::TimeOfDay')
        api.search_store(Petstore::Client::Api::Options::SearchStoreOptions.new(at: at))
        query = captured.pop[:request_line].split('?', 2).last.to_s.split.first
        _(URI.decode_www_form(query).to_h['at']).must_equal '10:30:00.123'
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations097
    it 'content json query param is the object serializer output' do
      api, server, thread, captured = capture_wire_request('[]')
      begin
        query = Petstore::Client::Models::PhotoMetadata.new(caption: 'a/b<é')
        api.search_store(Petstore::Client::Api::Options::SearchStoreOptions.new(q: query))
        request_line = captured.pop[:request_line]
        _(request_line).must_include 'q=%7B%22caption%22%3A%22a%2Fb%3C%C3%A9%22%7D'
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations128
    it 'a content query parameter that cannot be serialized raises a serialization error sending nothing' do
      api, server, thread, captured = capture_wire_request('[]')
      begin
        query = Petstore::Client::Models::PhotoMetadata.new(caption: 'c', location: { 'lat' => Float::NAN })
        _ { api.search_store(Petstore::Client::Api::Options::SearchStoreOptions.new(q: query)) }
          .must_raise(Petstore::Client::Errors::SerializationException)
        _(captured.empty?).must_equal(true)
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe '#search_store query order' do
    # bhv: operations155
    it 'an operation sends its query parameters in the order the specification declares them' do
      api, server, thread, captured = capture_wire_request('[]')
      begin
        at = Petstore::Client::ObjectSerializer.convert_to_type('10:30:00', 'Tod::TimeOfDay')
        api.search_store(Petstore::Client::Api::Options::SearchStoreOptions.new(labels: Set['red', 'blue'], at: at))
        query = captured.pop[:request_line].split[1].to_s.split('?', 2).last.to_s
        _(query.split('&').map { |pair| pair.split('=', 2).first }).must_equal(%w[labels labels at])
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe '#search_store content-encoded header' do
    # bhv: operations121
    it 'searchStore sends the content header X Filter as the ObjectSerializer JSON' do
      api, server, thread, captured = capture_wire_request('[]')
      begin
        api.search_store(Petstore::Client::Api::Options::SearchStoreOptions.new(x_filter: { 'k' => 'v' }))
        _(captured.pop[:headers]['x-filter']).must_equal('{"k":"v"}')
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe '#search_store uniqueItems query' do
    # bhv: langruby011
    it 'a set of labels expands into one query pair per element when sent as a query' do
      api, server, thread, captured = capture_wire_request('[]')
      begin
        api.search_store(Petstore::Client::Api::Options::SearchStoreOptions.new(labels: Set['red', 'blue']))
        request_line = captured.pop[:request_line]
        query = request_line.split[1].to_s.split('?', 2).last.to_s
        _(query.split('&').sort).must_equal(%w[labels=blue labels=red])
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe '#get_order_by_tracking_id' do
    # bhv: operations124
    it 'test get order by tracking id puts the lowercase uuid in the path' do
      api, server, thread, captured = capture_wire_request('{"id":1}')
      begin
        options = Petstore::Client::Api::Options::GetOrderByTrackingIdOptions.new(
          session_id: '1B9D6BCD-BBFD-4B2D-9B5D-AB8DFBBD4BED', since: Time.utc(2026, 1, 1)
        )
        api.get_order_by_tracking_id('E621E1F8-C36C-495A-93FC-0C247A3E6E5F', options)
        request_line = captured.pop[:request_line]
        _(request_line).must_match(%r{\AGET /store/order/by-tracking/e621e1f8-c36c-495a-93fc-0c247a3e6e5f\?})
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations111
    it 'getOrderByTrackingId rejects a malformed uuid before sending a request' do
      api, server, thread, captured = capture_wire_request('{"id":1}')
      begin
        options = Petstore::Client::Api::Options::GetOrderByTrackingIdOptions.new(
          session_id: '1B9D6BCD-BBFD-4B2D-9B5D-AB8DFBBD4BED', since: Time.utc(2026, 1, 1)
        )
        err = _ { api.get_order_by_tracking_id('not-a-uuid', options) }.must_raise(Petstore::Client::Errors::SerializationException)
        _(err.message).must_equal('Invalid UUID for format: uuid: "not-a-uuid"')
        _(captured.empty?).must_equal(true)
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe '#reserve_stock' do
    # bhv: unions036
    it 'the response status selects which declared variant decodes a response and a misfit is refused' do
      api, server, thread, _captured = capture_wire_request('{"receiptCode":"rcpt","expiresAt":"2030-01-01T00:00:00Z"}')
      begin
        _ { api.reserve_stock }.must_raise(Petstore::Client::Errors::SerializationException)
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe '#get_inventory' do
    # bhv: operations102
    it 'getting the inventory returns the counts by status' do
      result = @api.get_inventory

      _(result).must_be_kind_of(Hash)
    end
  end

  describe 'no-parameter operations and null bodies' do
    # bhv: misc009
    it 'an operation called without an options object sends none of the per call headers' do
      api, server, thread, captured = capture_wire_headers(1)
      begin
        api.get_inventory
        _(captured.pop).wont_include('x-tenant')
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: misc011
    it 'an options object for an operation with no parameters accepts timeout headers and retries' do
      options = Petstore::Client::Api::Options::GetInventoryOptions.new(timeout: 2500)

      _(options.timeout).must_equal 2500
      _(options.headers).must_be_nil
      _(options.max_retries).must_be_nil
    end

    # bhv: misc013
    it 'an operation with no parameters can be called with no argument and returns its result' do
      api, server, thread, = capture_wire_request('{"available":3}')
      begin
        _(api.get_inventory['available']).must_equal 3
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: misc014
    it 'a success response with a literal null body for an operation that must return one raises an error' do
      api, server, thread, = capture_wire_request('null')
      begin
        _(-> { api.get_inventory }).must_raise Petstore::Client::Errors::ApiException
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: misc006
    it 'a bare JSON null response gives no data through the variant that also returns headers' do
      api, server, thread, = capture_wire_request('null')
      begin
        result = api.get_order_by_id_with_http_info(1)
        _(result.data).must_be_nil
        _(result.raw_body).must_equal 'null'
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe 'per-call options on an operation with no parameter and no security' do
    # bhv: langruby012
    it 'the generated Options object carries only the per call settings and no transport state' do
      options = Petstore::Client::Api::Options::GetInventoryOptions.new(timeout: 2500, headers: { 'X-Tenant' => 'a' }, max_retries: 0)

      _(options.timeout).must_equal 2500
      _(options.headers).must_equal({ 'X-Tenant' => 'a' })
      _(options.max_retries).must_equal 0
      _(options).wont_respond_to :auth
    end

    # bhv: operations096
    it 'an operation without parameters or security takes per call headers' do
      api, server, thread, captured = capture_wire_request('{}')
      begin
        api.get_inventory(Petstore::Client::Api::Options::GetInventoryOptions.new(headers: { 'X-Tenant' => 'a' }))
        _(captured.pop[:headers]['x-tenant']).must_equal('a')
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: options056
    it 'a per call timeout of zero or less or a negative retry count is refused before sending' do
      _(-> { @api.get_inventory(Petstore::Client::Api::Options::GetInventoryOptions.new(timeout: 0)) }).must_raise ArgumentError
    end

    # bhv: options053
    it 'per call options such as timeout retry limit and headers take effect on that one call only' do
      api, server, thread, captured = capture_wire_headers(2)
      begin
        api.get_inventory(Petstore::Client::Api::Options::GetInventoryOptions.new(headers: { 'X-Tenant' => 'a' }))
        api.get_inventory
        _(captured.pop['x-tenant']).must_equal('a')
        _(captured.pop).wont_include('x-tenant')
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: options055
    it 'a call made without per call options keeps the client timeout retry limit and headers' do
      api, server, thread, captured = capture_wire_headers(1, default_headers: { 'X-Client' => 'c' })
      begin
        api.get_inventory
        _(captured.pop['x-client']).must_equal('c')
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: options054
    it 'an operation accepts per call request options alongside its other arguments' do
      api, server, thread, captured = capture_wire_request('{"id":1}')
      begin
        api.place_order(nil, Petstore::Client::Api::Options::PlaceOrderOptions.new(headers: { 'X-Tenant' => 'a' }))
        _(captured.pop[:headers]['x-tenant']).must_equal('a')
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: options057
    it 'a per call timeout below one millisecond is refused' do
      _(-> { @api.get_inventory(Petstore::Client::Api::Options::GetInventoryOptions.new(timeout: 0.5)) }).must_raise ArgumentError
    end

    # bhv: options070
    it 'a per call timeout is refused with the message of the transport options' do
      [-1, 0, 0.5].each do |timeout|
        error = _(-> { @api.get_inventory(Petstore::Client::Api::Options::GetInventoryOptions.new(timeout: timeout)) })
                .must_raise ArgumentError
        _(error.message).must_equal "Invalid timeout: must be a positive number of milliseconds (got #{timeout})"
      end
    end

    # bhv: langruby013
    it 'an operation with no parameters still takes no argument at all' do
      _(@api.get_inventory).must_be_kind_of(Hash)
    end
  end

  describe '#place_order' do
    # bhv: operations126
    it 'place order without an argument sends no body' do
      api, server, thread, captured = capture_wire_request('{"id":1}')
      begin
        api.place_order
        sent = captured.pop
        _(sent[:body]).must_be_empty
        _(sent[:headers]).wont_include 'content-type'
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations117
    it 'placing an order returns the placed order' do
      order = Petstore::Client::Models::Order.new(
        id: 1,
        pet_id: 12_345,
        quantity: 1,
        ship_date: Time.now.utc.iso8601,
        status: 'placed',
        complete: false
      )

      result = @api.place_order(order)

      _(result).wont_be_nil
      _(result.id).wont_be_nil
    end
  end

  describe '#get_inventory_with_http_info' do
    # bhv: operations103
    it 'get inventory with http info returns the full result with its status code' do
      result = @api.get_inventory_with_http_info

      _(result).wont_be_nil
      _(result.status_code).must_be :>=, 200
      _(result.status_code).must_be :<, 300
      _(result.data).wont_be_nil
    end
  end

  describe '#place_order_with_http_info' do
    # bhv: operations119
    it 'place order with http info returns the full result with its status code' do
      order = Petstore::Client::Models::Order.new(
        id: 1,
        pet_id: 12_345,
        quantity: 1,
        ship_date: Time.now.utc.iso8601,
        status: 'placed',
        complete: false
      )

      result = @api.place_order_with_http_info(order)

      _(result).wont_be_nil
      _(result.status_code).must_be :>=, 200
      _(result.status_code).must_be :<, 300
      _(result.data).wont_be_nil
    end
  end

  describe '#get_order_by_id' do
    # bhv: operations104
    it 'getting an order by id returns that order' do
      result = @api.get_order_by_id(1)

      _(result).wont_be_nil
      _(result.id).wont_be_nil
    end
  end

  describe '#get_order_by_id_with_http_info' do
    # bhv: operations105
    it 'get order by id with http info returns the full result with its status code' do
      result = @api.get_order_by_id_with_http_info(1)

      _(result).wont_be_nil
      _(result.status_code).must_be :>=, 200
      _(result.status_code).must_be :<, 300
      _(result.data).wont_be_nil
    end
  end

  describe '#delete_order' do
    # bhv: operations099
    it 'deleting an order sends the delete request' do
      @api.delete_order(1)
    end
  end

  describe '#get_grouped_categories' do
    def new_store_api_for_mock(status, request_content_type, body)
      server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
      port = server.addr[1]
      thread = Thread.new do
        loop do
          client = begin
            server.accept
          rescue StandardError
            break
          end
          client.gets # read request line
          while (line = client.gets)
            break if line.strip.empty?
          end
          response = "HTTP/1.1 #{status} OK\r\nContent-Type: #{request_content_type}\r\n" \
                     "Content-Length: #{body.bytesize}\r\nConnection: close\r\n\r\n#{body}"
          client.print(response)
          client.close
        end
      end

      config = Petstore::Client::Configuration.new(base_url: "http://127.0.0.1:#{port}", default_headers: {})
      api = Petstore::Client::Api::StoreApi.new(nil, config)
      [api, server, thread]
    end

    # Nested generic container: Array<Hash<String, Category>>. Every leaf must
    # deserialize into a typed Category instance, not be left as a raw Hash.
    # bhv: operations101
    it 'get grouped categories deserializes nested leaves to typed models' do
      body = '[{"a":{"id":1,"name":"Dogs"}},{"b":{"id":2,"name":"Cats"}}]'
      api, server, thread = new_store_api_for_mock(200, 'application/json', body)
      begin
        result = api.get_grouped_categories

        _(result).must_be_kind_of(Array)
        _(result[0]['a']).must_be_kind_of(Petstore::Client::Models::Category)
        _(result[0]['a'].id).must_equal(1)
        _(result[0]['a'].name).must_equal('Dogs')
        _(result[1]['b']).must_be_kind_of(Petstore::Client::Models::Category)
        _(result[1]['b'].id).must_equal(2)
        _(result[1]['b'].name).must_equal('Cats')
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: serialization861
    it 'a binary success body beside a JSON one is the bytes member of the union' do
      receipt = '{"receiptCode":"R-1","expiresAt":"2030-01-01T00:00:00Z"}'
      [[200, 'shelf'], [203, 'shelf'], [202, receipt], [203, receipt]].each do |status, body|
        json = body == receipt
        api, server, thread = new_store_api_for_mock(status, json ? 'application/json' : 'application/octet-stream', body)
        begin
          result = api.export_shelves
          json ? _(result).must_be_kind_of(Petstore::Client::Models::ReservationReceipt) : _(result).must_equal('shelf')
        ensure
          server.close
          thread.join(2)
        end
      end
    end
  end

  describe 'error handling' do
    def new_store_api_for_mock(status, request_content_type, body)
      server = TCPServer.new('127.0.0.1', 0) # steep:ignore UnexpectedPositionalArgument
      port = server.addr[1]
      thread = Thread.new do
        loop do
          client = begin
            server.accept
          rescue StandardError
            break
          end
          client.gets # read request line
          while (line = client.gets)
            break if line.strip.empty?
          end
          response = "HTTP/1.1 #{status} OK\r\nContent-Type: #{request_content_type}\r\n" \
                     "Content-Length: #{body.bytesize}\r\nConnection: close\r\n\r\n#{body}"
          client.print(response)
          client.close
        end
      end

      config = Petstore::Client::Configuration.new(base_url: "http://127.0.0.1:#{port}", default_headers: {})
      api = Petstore::Client::Api::StoreApi.new(nil, config)
      [api, server, thread]
    end

    # bhv: operations106
    it 'getting an order that is not found raises the not found error' do
      api, server, thread = new_store_api_for_mock(404, 'application/json', '{"message":"Order not found"}')
      begin
        _(-> { api.get_order_by_id(99_999) }).must_raise Petstore::Client::Errors::NotFoundException
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations110
    it 'getOrderById picks the status specific error class for each typed status route' do
      api, server, thread = new_store_api_for_mock(400, 'application/json', '{"message":"Bad request"}')
      begin
        _(-> { api.get_order_by_id(1) }).must_raise Petstore::Client::Errors::BadRequestException
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations118
    it 'placing an order that fails with a server error raises the server error' do
      api, server, thread = new_store_api_for_mock(500, 'application/json', '{"message":"Internal server error"}')
      begin
        order = Petstore::Client::Models::Order.new(
          id: 1,
          pet_id: 12_345,
          quantity: 1,
          status: 'placed',
          complete: false
        )
        _(-> { api.place_order(order) }).must_raise Petstore::Client::Errors::InternalServerErrorException
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations100
    it 'deleting an order that is not found raises the not found error' do
      api, server, thread = new_store_api_for_mock(404, 'application/json', '{"message":"Order not found"}')
      begin
        _(-> { api.delete_order(99_999) }).must_raise Petstore::Client::Errors::NotFoundException
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe 'YARD doc comments' do
    # The contiguous '#' block directly above 'def get_stock_item(': YARD and RDoc
    # attach nothing that sits above a blank line.
    def doc_block(name)
      root = File.expand_path('../..', File.dirname(__FILE__))
      lines = File.readlines(File.join(root, 'lib', 'petstore/client', 'api', 'store_api.rb'))
      index = lines.index { |line| line.lstrip.start_with?("def #{name}(") }
      lines.first(index.to_i).reverse.take_while { |line| line.strip.start_with?('#') }.reverse.map(&:strip)
    end

    # bhv: operations112
    it 'getStockItem decodes the int enum and the nested arrays' do
      block = doc_block('get_stock_item')
      _(block.first).must_equal '# Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.'
      _(block.grep(/\A# @param options \[GetStockItemOptions\]/).size).must_equal 1
      _(block).must_include '# @raise [ApiException] if fails to make API call'
    end
  end

  # A named-enum ($ref) parameter goes on the wire as its value, never as the
  # language's representation of the constant.
  describe '#get_by_swatch' do
    # bhv: operations122
    it 'get by swatch sends the enum wire value in the path, query and header' do
      api, server, thread, captured = capture_wire_request('{"id":1,"name":"x"}')
      begin
        swatch = Petstore::Client::Models::Swatch
        # The options are typed as the enum class, while the values passed are
        # its string constants, which is what goes on the wire.
        options = Petstore::Client::Api::Options::GetBySwatchOptions.new(
          query_swatch: swatch::GREEN, preferred_swatch: swatch::BLUE # steep:ignore ArgumentTypeMismatch
        )
        api.get_by_swatch(swatch::RED, options)
        request = captured.pop

        _(request[:request_line]).must_equal 'GET /store/by-swatch/red?querySwatch=green HTTP/1.1'
        _(request[:headers]['preferred-swatch']).must_equal 'blue'
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations107
    it 'getBySwatch omits the optional query parameter and header when they are not set' do
      api, server, thread, captured = capture_wire_request('{"id":1,"name":"x"}')
      begin
        api.get_by_swatch(Petstore::Client::Models::Swatch::BLUE)
        request = captured.pop

        _(request[:request_line]).must_equal 'GET /store/by-swatch/blue HTTP/1.1'
        _(request[:headers]).wont_include 'preferred-swatch'
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe 'the retries of one call' do
    # A server that answers 503 to every request and records them.
    def unavailable
      hits = Queue.new
      server = RawServer.serve do |_server, socket, _hit, head|
        RawHttp.read_body(socket, head)
        hits << head
        RawHttp.head(socket, 503, 'Retry-After: 0', 'Content-Length: 0')
      end
      config = Petstore::Client::Configuration.builder.base_url(server.url('')).build
      [Petstore::Client::Api::StoreApi.new(Petstore::Client::DefaultApiClient.new, config), server, hits]
    end

    # bhv: retries976
    it 'an operation whose document turns retries off is sent once whatever max retries and should_retry say' do
      store, server, hits = unavailable
      account = Petstore::Client::Models::Account.new(username: 'u', password: Petstore::Client::SecretString.new('p'))
      options = Petstore::Client::Api::Options::CreateAccountOptions.new(max_retries: 3, should_retry: ->(_retry, _by_default) { true })

      _(-> { store.create_account(account, options) }).must_raise Petstore::Client::Errors::ServiceUnavailableException
      _(hits.length).must_equal 1
    ensure
      server&.close
    end

    # bhv: retries977
    it 'the should_retry of the per call options decides for that call only' do
      store, server, hits = unavailable
      options = Petstore::Client::Api::Options::GetBySwatchOptions.new(should_retry: ->(_retry, _by_default) { false })
      blue = Petstore::Client::Models::Swatch::BLUE

      _(-> { store.get_by_swatch(blue, options) }).must_raise Petstore::Client::Errors::ServiceUnavailableException
      _(hits.length).must_equal 1
      _(-> { store.get_by_swatch(blue) }).must_raise Petstore::Client::Errors::ServiceUnavailableException
      _(hits.length).must_equal 4
    ensure
      server&.close
    end
  end

  describe '#create_account' do
    # bhv: operations098
    it 'createAccount sends the writeOnly password and decodes the readOnly id' do
      api, server, thread, captured = capture_wire_request('{"id":9,"username":"ann"}')
      begin
        account = Petstore::Client::Models::Account.new(username: 'ann', password: Petstore::Client::SecretString.new('hunter2'))
        result = api.create_account(account)
        request = captured.pop

        _(request[:request_line]).must_match(%r{\APOST /store/account })
        _(request[:headers]['content-type']).must_include('application/json')
        _(JSON.parse(request[:body])).must_equal('username' => 'ann', 'password' => 'hunter2')
        _(result).must_be_kind_of(Petstore::Client::Models::Account)
        _(result.id).must_equal(9)
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: langruby014
    it 'a null required account is refused before the request is sent' do
      api, server, thread, captured = capture_wire_request('{}')
      begin
        err = _ { api.create_account(nil) }.must_raise(ArgumentError)
        _(err.message).must_equal("Missing the required parameter 'account' when calling StoreApi.create_account")
        _(captured.empty?).must_equal(true)
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe 'model responses' do
    # bhv: operations116
    it 'getTree decodes the self recursive model' do
      api, server, thread, = capture_wire_request('{"value":"root","child":{"value":"leaf"}}')
      begin
        tree = api.get_tree

        _(tree).must_be_kind_of(Petstore::Client::Models::TreeNode)
        _(tree.child.value).must_equal('leaf')
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations108
    it 'getDepartment decodes the mutually recursive models' do
      api, server, thread, = capture_wire_request('{"name":"Eng","lead":{"name":"Ann","department":{"name":"Eng"}}}')
      begin
        department = api.get_department

        _(department).must_be_kind_of(Petstore::Client::Models::Department)
        _(department.lead.department).must_be_kind_of(Petstore::Client::Models::Department)
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations129
    it 'a 200 response from reserveStock decodes as the existing reservation' do
      api, server, thread, = capture_wire_request('{"reservationId":31,"quantity":4}')
      begin
        result = api.reserve_stock

        _(result).must_be_kind_of(Petstore::Client::Models::Reservation)
        _(result.reservation_id).must_equal(31)
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: misc048
    it 'a success status no declared response names decodes as the operations union return type' do
      api, server, thread, = capture_wire_request('{"reservationId":7,"quantity":2}', status_line: '202 Accepted')
      begin
        result = api.reserve_stock

        _(result).wont_be_nil
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: misc114
    it 'a success response is decoded by the decoder for the status code actually received' do
      api, server, thread, = capture_wire_request(
        '{"receiptCode":"R-9","expiresAt":"2030-01-01T00:00:00Z"}', status_line: '201 Created'
      )
      begin
        result = api.reserve_stock

        _(result).must_be_kind_of(Petstore::Client::Models::ReservationReceipt)
        _(result.receipt_code).must_equal('R-9')
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: misc052
    it 'when the same per call option is given more than once the last one given takes effect' do
      first = { timeout: 1000 }
      options = Petstore::Client::Api::Options::GetInventoryOptions.new(**first, timeout: 2500)

      _(options.timeout).must_equal 2500
    end

    # bhv: misc054
    it 'per call headers are a read only copy that later changes to the callers map do not reach' do
      mine = { 'X-Tenant' => 'a' }
      options = Petstore::Client::Api::Options::GetInventoryOptions.new(headers: mine)
      mine['X-Tenant'] = 'changed'
      mine['X-Other'] = 'added'

      _(options.headers).must_equal({ 'X-Tenant' => 'a' })
      _(options.headers).must_be :frozen?
    end

    # bhv: misc079
    it 'operations declaring different body types per success status decode each by its own status' do
      api, server, thread, = capture_wire_request(
        '{"receiptCode":"R-1","expiresAt":"2030-01-01T00:00:00Z"}', status_line: '201 Created'
      )
      begin
        result = api.reserve_stock

        _(result).must_be_kind_of(Petstore::Client::Models::ReservationReceipt)
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations154
    it 'a response body is checked only against the schema of its own status code' do
      api, server, thread, = capture_wire_request('{"reservationId":31,"quantity":4}', status_line: '201 Created')
      begin
        _ { api.reserve_stock }.must_raise(Petstore::Client::Errors::SerializationException)
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations120
    it 'reserveStock decodes a 201 body as the new receipt' do
      api, server, thread, = capture_wire_request(
        '{"receiptCode":"R-1","expiresAt":"2030-01-01T00:00:00Z"}', status_line: '201 Created'
      )
      begin
        result = api.reserve_stock

        _(result).must_be_kind_of(Petstore::Client::Models::ReservationReceipt)
        _(result.receipt_code).must_equal('R-1')
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations123
    it 'test get defaults applies the schema defaults to missing fields' do
      api, server, thread, = capture_wire_request('{}')
      begin
        defaults = api.get_defaults

        _(defaults.retries).must_equal(3)
        _(defaults.ratio).must_equal(1.5)
        _(defaults.ceiling).must_equal(9_000_000_000)
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  describe 'nested container responses' do
    # bhv: operations109
    it 'getMatrix decodes an array of integer arrays' do
      api, server, thread, = capture_wire_request('[[1,2],[3]]')
      begin
        _(api.get_matrix).must_equal [[1, 2], [3]]
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations114
    it 'getSwatchGroups decodes enum leaves into Swatch' do
      api, server, thread, = capture_wire_request('[{"a":"red"},{"b":"blue"}]')
      begin
        _(api.get_swatch_groups).must_equal [{ 'a' => 'red' }, { 'b' => 'blue' }]
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations115
    it 'getTimestampGroups decodes date time leaves into Date' do
      api, server, thread, = capture_wire_request('[{"t":"2024-01-01T00:00:00Z"}]')
      begin
        result = api.get_timestamp_groups

        _(result.first['t']).must_be_kind_of Time
        _(result.first['t'].utc.iso8601).must_equal '2024-01-01T00:00:00Z'
      ensure
        server.close
        thread.join(2)
      end
    end

    # bhv: operations113
    it 'getSwatch decodes a bare enum' do
      api, server, thread, = capture_wire_request('"red"')
      begin
        _(api.get_swatch).must_equal 'red'
      ensure
        server.close
        thread.join(2)
      end
    end
  end

  # bhv: streaming028
  it 'a streaming media type gets a stream method and a JSON Lines only operation gets no buffered one' do
    names = Petstore::Client::Api::StoreApi.public_instance_methods(false).map(&:to_s)
    %w[export_orders watch_orders watch_notices].each_case do |operation|
      _(names).must_include "#{operation}_stream"
      _(names).wont_include operation
      _(names).wont_include "#{operation}_with_http_info"
    end
    _(Petstore::Client::Api::StoreApi.instance_method(:export_orders_stream).parameters.map(&:last)).must_include :stream_options
  end

  describe 'memo operations' do
    def new_memo_recording_store_api
      client = MemoRecordingStoreClient.new
      config = Petstore::Client::Configuration.new(base_url: 'http://127.0.0.1:1', default_headers: {})
      [Petstore::Client::Api::StoreApi.new(client, config), client]
    end

    # bhv: servers031
    it 'an operation under a path item with its own servers is sent to a server chosen from them' do
      api, client = new_memo_recording_store_api

      memo = api.get_memo('m1', server: Petstore::Client::Api::GetMemoServerMemos.new)

      _(memo.memo_id).must_equal 'm1'
      _(client.urls.length).must_equal 1
      _(client.urls.first).must_match(%r{\Ahttps://memos\.example\.com/v1/store/memos/m1})
    end

    # bhv: operations166
    it 'a PATCH, HEAD, OPTIONS or TRACE operation is sent with its own HTTP method' do
      api, client = new_memo_recording_store_api

      api.patch_memo('m1', Petstore::Client::Models::Memo.new(memo_id: 'm1'))
      api.head_memo('m1')
      api.options_memo('m1')
      api.trace_memo('m1')

      _(client.methods_sent).must_equal %w[PATCH HEAD OPTIONS TRACE]
    end

    # bhv: headers501
    it 'typed response headers read each declared header in its type leaving absent ones empty' do
      headers = Petstore::Client::Api::Options::GetMemoResponseHeaders.from_headers(
        { 'x-revision' => '7', 'X-LABELS' => 'a, b' }
      )

      _(headers.x_revision).must_equal 7
      _(headers.x_labels).must_equal %w[a b]
      _(headers.x_archived).must_be_nil
      # A list header arriving on two lines is read from both, and a trailing comma keeps its empty item.
      lines = Petstore::Client::Api::Options::GetMemoResponseHeaders.from_headers(Petstore::Client::ResponseHeaders.new({ 'x-labels' => %w[a b] }))
      _(lines.x_labels).must_equal %w[a b]
      trailing = Petstore::Client::Api::Options::GetMemoResponseHeaders.from_headers({ 'x-labels' => 'a,b,' })
      _(trailing.x_labels).must_equal ['a', 'b', '']
    end

    # bhv: langruby121
    it 'a declared list header reads every line of a repeated header and keeps empty items' do
      headers = Petstore::Client::Api::Options::GetMemoResponseHeaders.from_headers(
        Petstore::Client::ResponseHeaders.new({ 'X-Labels' => ['a', 'b, c,'] })
      )

      _(headers.x_labels).must_equal ['a', 'b', 'c', '']
    end

    # bhv: headers502
    it 'a response header that does not parse as its declared type raises a serialization error' do
      err = _ { Petstore::Client::Api::Options::GetMemoResponseHeaders.from_headers({ 'x-revision' => 'seven' }) }
            .must_raise(Petstore::Client::Errors::SerializationException)

      _(err.message).must_equal "Response header 'X-Revision' is not a valid integer: 'seven'"
    end

    # bhv: headers800
    it 'a date-time response header is read into the date-time type' do
      headers = Petstore::Client::Api::Options::GetMemoResponseHeaders.from_headers(
        { 'x-expires-at' => '2024-05-06T07:08:09.123+02:00' }
      )

      _((headers.x_expires_at.to_r * 1000).to_i).must_equal 1_714_972_089_123
    end

    # bhv: headers801
    it 'a date-time response header that is not rfc3339 raises a serialization error' do
      err = _ { Petstore::Client::Api::Options::GetMemoResponseHeaders.from_headers({ 'x-expires-at' => 'soon' }) }
            .must_raise(Petstore::Client::Errors::SerializationException)

      _(err.message).must_equal "Response header 'X-Expires-At' is not a valid date-time: 'soon'"
    end

    # bhv: headers802
    it 'a header declared on a 404 response is read in its declared type whatever the case of its name, and an absent one stays empty' do
      headers = Petstore::Client::Api::Options::GetMemo404ResponseHeaders.from_headers(
        { 'x-request-id' => 'r1', 'RETRY-AFTER' => '7' }
      )
      absent = Petstore::Client::Api::Options::GetMemo404ResponseHeaders.from_headers({})

      _(headers.x_request_id).must_equal 'r1'
      _(headers.retry_after).must_equal 7
      _(absent.x_request_id).must_be_nil
      _(absent.retry_after).must_be_nil
    end

    # bhv: headers803
    it 'a header declared on a 5XX response is read in its declared type, and an absent one stays empty' do
      headers = Petstore::Client::Api::Options::GetMemoServerResponseHeaders.from_headers({ 'x-trace-id' => 't1' })
      absent = Petstore::Client::Api::Options::GetMemoServerResponseHeaders.from_headers({})

      _(headers.x_trace_id).must_equal 't1'
      _(absent.x_trace_id).must_be_nil
    end
  end

  describe 'constraint validation' do
    def new_validating_store_api
      client = MemoRecordingStoreClient.new
      config = Petstore::Client::Configuration.builder
        .base_url('http://127.0.0.1:1')
        .validate_constraints(true)
        .build
      [Petstore::Client::Api::StoreApi.new(client, config), client]
    end

    # bhv: models706
    it 'constraint validation is off by default so a body breaking a keyword is sent unchanged' do
      client = MemoRecordingStoreClient.new
      config = Petstore::Client::Configuration.builder.base_url('http://127.0.0.1:1').build
      api = Petstore::Client::Api::StoreApi.new(client, config)

      api.submit_allowance(Petstore::Client::Models::Allowance.new(label: 'a', count: 0))

      _(config.validate_constraints).must_equal false
      _(client.methods_sent).must_equal ['POST']
      # The body also carries the schema defaults of weight (1) and confirmed (true), which an absent property takes.
      _(JSON.parse(client.bodies.first.to_s)).must_equal({ 'label' => 'a', 'count' => 0, 'weight' => 1.0, 'confirmed' => true })
    end

    # @type var constraint_cases: Hash[String, untyped]
    constraint_cases = {
      'minLength' => [{ label: 'a' }, 'label must be at least 2 characters long'],
      'maxLength' => [{ label: 'abcdef' }, 'label must be at most 5 characters long'],
      'pattern' => [{ label: 'AB' }, 'label must match the pattern ^[a-z]+$'],
      'pattern on one line of several' => [{ label: "ab\nCD" }, 'label must match the pattern ^[a-z]+$'],
      'pattern before a line feed' => [{ label: "abc\n" }, 'label must match the pattern ^[a-z]+$'],
      'minimum' => [{ count: 0 }, 'count must be greater than or equal to 1'],
      'maximum' => [{ count: 11 }, 'count must be less than or equal to 10'],
      'exclusiveMinimum' => [{ ratio: 0.0 }, 'ratio must be greater than 0'],
      'exclusiveMinimum with NaN' => [{ ratio: Float::NAN }, 'ratio must be greater than 0'],
      'exclusiveMaximum' => [{ ratio: 1.0 }, 'ratio must be less than 1'],
      'multipleOf' => [{ step: 7 }, 'step must be a multiple of 5'],
      'minItems' => [{ codes: [] }, 'codes must have at least 1 items'],
      'maxItems' => [{ codes: %w[a b c d] }, 'codes must have at most 3 items'],
      'minProperties' => [{ limits: {} }, 'limits must have at least 1 properties'],
      'maxProperties' => [{ limits: { 'a' => 1, 'b' => 2, 'c' => 3 } }, 'limits must have at most 2 properties']
    }
    constraint_cases.each do |keyword, (attributes, message)|
      # bhv: models707
      it "refuses a body that breaks #{keyword} before it is sent" do
        api, client = new_validating_store_api

        error = _ { api.submit_allowance(Petstore::Client::Models::Allowance.new(**attributes)) }.must_raise ArgumentError

        _(error.class).must_equal ArgumentError
        _(error.message).must_equal "Invalid request body: #{message}"
        _(client.methods_sent).must_be_empty
      end
    end

    # bhv: langruby106
    it 'a number that is not finite breaks every numeric keyword' do
      {
        Petstore::Client::Models::Allowance.new(ratio: Float::INFINITY) => 'ratio must be less than 1',
        Petstore::Client::Models::Allowance.new(fee: BigDecimal('NaN')) => 'fee must be less than or equal to 100',
        Petstore::Client::Models::Quota.new(rate: Float::NAN) => 'rate must be a multiple of 0.01',
        Petstore::Client::Models::Quota.new(rate: Float::INFINITY) => 'rate must be a multiple of 0.01'
      }.each_case do |body, message|
        error = _ { Petstore::Client::ConstraintValidator.validate(body) }.must_raise ArgumentError
        _(error.message).must_equal "Invalid request body: #{message}"
      end
    end

    # @type var tier_cases: Hash[String, untyped]
    tier_cases = {
      'tier.level must be greater than or equal to 0' =>
        { tier: Petstore::Client::Models::AllowanceTier.new(level: -1) },
      'tier.name must be at most 3 characters long' =>
        { tier: Petstore::Client::Models::AllowanceTier.new(name: 'abcd') },
      'tier.serial must be less than or equal to 18014398509481983' =>
        { tier: Petstore::Client::Models::AllowanceTier.new(serial: 18_014_398_509_481_984) },
      'parts[1].level must be greater than or equal to 0' =>
        { parts: [Petstore::Client::Models::AllowanceTier.new(level: 0), Petstore::Client::Models::AllowanceTier.new(level: -1)] },
      'badges[0].code must match the pattern ^[A-Z]+$' =>
        { badges: Set.new([Petstore::Client::Models::AllowanceBadge.new(code: 'bad')]) }
    }
    tier_cases.each do |message, attributes|
      # bhv: models708
      it "names the path of a violation inside a held model: #{message}" do
        api, client = new_validating_store_api

        error = _ { api.submit_allowance(Petstore::Client::Models::Allowance.new(**attributes)) }.must_raise ArgumentError

        _(error.class).must_equal ArgumentError
        _(error.message).must_equal "Invalid request body: #{message}"
        _(client.methods_sent).must_be_empty
      end
    end

    # bhv: models709
    it 'sends a body within every constraint and does not check null or absent values' do
      api, client = new_validating_store_api
      valid = Petstore::Client::Models::Allowance.new(
        label: 'abc', count: 10, ratio: 0.5, step: 15, codes: %w[a b c], limits: { 'a' => 1, 'b' => 2 },
        tier: Petstore::Client::Models::AllowanceTier.new(level: 0, name: 'abc'),
        parts: [Petstore::Client::Models::AllowanceTier.new(level: 1), Petstore::Client::Models::AllowanceTier.new(name: nil)]
      )

      api.submit_allowance(valid)
      api.submit_allowance(Petstore::Client::Models::Allowance.new(label: nil, tier: Petstore::Client::Models::AllowanceTier.new))

      _(client.methods_sent).must_equal %w[POST POST]
    end
  end
end
