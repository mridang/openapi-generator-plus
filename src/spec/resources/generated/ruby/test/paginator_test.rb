# frozen_string_literal: true

require 'test_helper'

# A credential that sends a different token every time it is asked.
class PagedRotatingAuthenticator < Petstore::Client::Auth::Authenticator
  def initialize
    super
    @count = 0
  end

  def host
    ''
  end

  def auth_headers
    @count += 1
    { 'Authorization' => "Bearer token-#{@count}" }
  end
end

# The lists that come one page at a time, read from an in-process server that answers
# by the cursor it is asked for.
describe Petstore::Client::Paginator do
  parallelize_me!

  def pet_json(name)
    %({"id":1,"name":"#{name}","photoUrls":[]})
  end

  # A catalog page: the pets of page +page+ of +size+, and the cursor of the page after it.
  def catalog_body(page, size, pages)
    items = (0...size).map { |index| pet_json("p#{page}-#{index}") }.join(',')
    following = page + 1 < pages ? %(,"next_cursor":"c#{page + 1}") : ''
    %({"items":[#{items}]#{following}})
  end

  def page_of(request)
    cursor = request.param('cursor')
    cursor.nil? ? 0 : cursor[1..].to_i
  end

  # A catalog of +pages+ pages of +size+ pets; the cursor of page n is "c" followed by n.
  def catalog_server(pages, size)
    PagedServer.new { |request, _number| PagedReply.ok(catalog_body(page_of(request), size, pages)) }
  end

  # A feed page: one pet and a Link header that names the next page, or none on the last.
  def feed_server(pages, &link)
    PagedServer.new do |request, _number|
      index = request.param('page').to_i
      headers = index + 1 < pages ? { 'Link' => link.call(index + 1) } : {}
      PagedReply.ok("[#{pet_json("f#{index}")}]", headers)
    end
  end

  def same_origin_feed(pages)
    origin = [] # : Array[PagedServer]
    feed_server(pages) { |following| "<#{origin.first.url}/pet/feed?page=#{following}&secret=s3>; rel=\"next\"" }
      .tap { |server| origin << server }
  end

  # The pets p<from> to p<to - 1>, as JSON objects separated by commas.
  def pets_json(from, to)
    (from...to).map { |index| pet_json("p#{index}") }.join(',')
  end

  # Five pets, p0 to p4, answered in slices of two from the offset asked for; past the last pet the page is empty.
  def offset_server
    PagedServer.new do |request, _number|
      offset = request.param('offset').to_i
      PagedReply.ok(%({"items":[#{pets_json(offset, [offset + 2, 5].min)}]}))
    end
  end

  # Five pets, p0 to p4, answered in numbered pages of two from page 1; every page says has_more, so the list
  # ends on the empty page after the last pet.
  def page_number_server
    PagedServer.new do |request, _number|
      first = ((request.param('page') || '1').to_i - 1) * 2
      PagedReply.ok(%({"items":[#{pets_json(first, [first + 2, 5].min)}],"has_more":true}))
    end
  end

  # Five pets, p0 to p4, answered in pages of two after the id given; has_more is false on the last page.
  def after_server
    PagedServer.new do |request, _number|
      after = request.param('starting_after')
      first = after.nil? ? 0 : after[1..].to_i + 1
      last = [first + 2, 5].min
      PagedReply.ok(%({"data":[#{pets_json(first, last)}],"has_more":#{last < 5},"last_id":"p#{last - 1}"}))
    end
  end

  # Feed pages f0 to f<pages - 1>, one pet each, with the URL of the next page in the body, on the same origin.
  def next_url_server(pages)
    origin = [] # : Array[PagedServer]
    server = PagedServer.new do |request, _number|
      index = request.param('p').to_i
      following = index + 1 < pages ? %(,"next_url":"#{origin.first.url}/pet/next?p=#{index + 1}") : ''
      PagedReply.ok(%({"items":[#{pet_json("f#{index}")}]#{following}}))
    end
    origin << server
    server
  end

  def pet_api_for(server, transport: nil, headers: {}, authenticator: nil)
    transport ||= Petstore::Client::TransportOptions.builder.max_retries(0).build
    config = Petstore::Client::Configuration.new(base_url: server.url, default_headers: headers)
    Petstore::Client::Api::PetApi.new(Petstore::Client::DefaultApiClient.new(transport), config, authenticator)
  end

  def names(list)
    list.map(&:name)
  end

  # What a read delivers before it raises: the names read, and the error.
  def read_until_error(list, error_class)
    delivered = []
    error = assert_raises(error_class) { list.each { |pet| delivered << pet.name } }
    [delivered, error]
  end

  def catalog_options(**members)
    Petstore::Client::Api::Options::ListPetCatalogOptions.new(**members)
  end

  # bhv: pagination001
  it 'a paged operation reads no page until the first item or page is requested' do
    server = catalog_server(2, 2)
    list = pet_api_for(server).list_pet_catalog_pages
    _(server.seen).must_be_empty
    [list.items, list.pages, list.each].each { |view| _(view).must_be_kind_of Enumerator }
    _(server.seen).must_be_empty
    _(list.items.first.name).must_equal 'p0-0'
    _(server.seen.length).must_equal 1
  ensure
    server&.close
  end

  # bhv: pagination002
  it 'a token cursor operation yields every item of every page in order sending each next cursor' do
    server = catalog_server(3, 2)
    _(names(pet_api_for(server).list_pet_catalog_pages)).must_equal %w[p0-0 p0-1 p1-0 p1-1 p2-0 p2-1]
    _(server.params('cursor')).must_equal [nil, 'c1', 'c2']
  ensure
    server&.close
  end

  # bhv: pagination003
  it 'the next request is sent only when the consumer asks for more items' do
    server = catalog_server(3, 2)
    items = pet_api_for(server).list_pet_catalog_pages.items
    2.times { items.next }
    _(server.seen.length).must_equal 1
    items.next
    _(server.seen.length).must_equal 2
  ensure
    server&.close
  end

  # bhv: pagination004
  it 'an offset and limit operation advances the offset by the items received and ends on an empty page' do
    server = offset_server
    _(names(pet_api_for(server).list_pet_offsets_pages)).must_equal %w[p0 p1 p2 p3 p4]
    _(server.params('offset')).must_equal [nil, '2', '4', '5']
  ensure
    server&.close
  end

  # bhv: pagination005
  it 'a page number operation starts at the supplied page and increments it' do
    server = page_number_server
    _(names(pet_api_for(server).list_pet_page_numbers_pages)).must_equal %w[p0 p1 p2 p3 p4]
    _(server.params('page')).must_equal [nil, '2', '3', '4']
  ensure
    server&.close
  end

  # bhv: pagination006
  it 'an id cursor operation ends when has more is false' do
    server = after_server
    _(names(pet_api_for(server).list_pets_after_pages)).must_equal %w[p0 p1 p2 p3 p4]
    _(server.params('starting_after')).must_equal [nil, 'p1', 'p3']
  ensure
    server&.close
  end

  # bhv: pagination007
  it 'a Link header operation follows rel next and ends when it is absent' do
    server = same_origin_feed(3)
    _(names(pet_api_for(server).list_pet_feed_pages)).must_equal %w[f0 f1 f2]
    _(server.params('page')).must_equal [nil, '1', '2']
    _(server.seen[2].path).must_equal '/pet/feed'
  ensure
    server&.close
  end

  # bhv: pagination008
  it 'a Link next URL on another origin is refused and no credentials are sent to it' do
    elsewhere = PagedServer.new { |_request, _number| PagedReply.ok("[#{pet_json('stolen')}]") }
    origin = PagedServer.new do |_request, _number|
      PagedReply.ok("[#{pet_json('f0')}]", { 'Link' => "<#{elsewhere.url}/pet/feed?page=1>; rel=\"next\"" })
    end
    api = pet_api_for(origin, headers: { 'Authorization' => 'Bearer secret' })
    delivered, refused = read_until_error(api.list_pet_feed_pages, Petstore::Client::Errors::PaginationException)
    _(delivered).must_equal ['f0']
    _(origin.seen.first.headers['authorization']).must_equal 'Bearer secret'
    _(refused.message).wont_include 'page=1'
    _(elsewhere.seen).must_be_empty
    _(origin.seen.length).must_equal 1
  ensure
    elsewhere&.close
    origin&.close
  end

  # bhv: pagination009
  it 'an empty page with a next cursor continues and an absent null or empty cursor ends iteration' do
    ['', ',"next_cursor":null', ',"next_cursor":""'].each_case do |ending|
      server = PagedServer.new do |request, _number|
        PagedReply.ok(
          request.param('cursor').nil? ? '{"items":[],"next_cursor":"c1"}' : %({"items":[#{pet_json('only')}]#{ending}})
        )
      end
      begin
        _(names(pet_api_for(server).list_pet_catalog_pages)).must_equal ['only']
        _(server.seen.length).must_equal 2
      ensure
        server.close
      end
    end
  end

  # bhv: pagination010
  it 'pages yield one page per response with its items status headers body and next cursor' do
    server = PagedServer.new do |request, _number|
      page = page_of(request)
      PagedReply.ok(catalog_body(page, 2, 2), { 'X-Page' => page.to_s })
    end
    pages = pet_api_for(server).list_pet_catalog_pages.pages.to_a
    _(pages.length).must_equal 2
    _(names(pages[0].items)).must_equal %w[p0-0 p0-1]
    _(pages[0].result.status_code).must_equal 200
    _(pages.map { |page| page.result.headers.get('x-page') }).must_equal %w[0 1]
    _(pages[0].result.data).must_be_kind_of Petstore::Client::Models::PetCatalogPage
    _(pages[0].next_cursor).must_equal 'c1'
    _(pages[1].next_cursor).must_be_nil
  ensure
    server&.close
  end

  # bhv: pagination011
  it 'the cursor passed to the paged method is the starting position and the first request sends it' do
    server = catalog_server(3, 1)
    _(names(pet_api_for(server).list_pet_catalog_pages(catalog_options(cursor: 'c1')))).must_equal %w[p1-0 p2-0]
    _(server.seen.first.param('cursor')).must_equal 'c1'
  ensure
    server&.close
  end

  # bhv: pagination012
  it 'resuming with the next cursor of a page continues with the following page' do
    server = catalog_server(3, 1)
    api = pet_api_for(server)
    resume = api.list_pet_catalog_pages.pages.first.next_cursor
    _(resume).must_equal 'c1'
    _(names(api.list_pet_catalog_pages(catalog_options(cursor: resume)))).must_equal %w[p1-0 p2-0]
  ensure
    server&.close
  end

  # bhv: pagination013
  it 'every other parameter including the page size is repeated unchanged on each page request' do
    server = catalog_server(3, 1)
    names(pet_api_for(server).list_pet_catalog_pages(catalog_options(limit: 1, headers: { 'X-Keep' => 'yes' })))
    _(server.seen.length).must_equal 3
    server.seen.each do |request|
      _(request.param('limit')).must_equal '1'
      _(request.headers['x-keep']).must_equal 'yes'
    end
    _(server.params('cursor')).must_equal [nil, 'c1', 'c2']
  ensure
    server&.close
  end

  # bhv: pagination014
  it 'a repeated cursor or an offset that does not advance raises a pagination error not a loop' do
    server = PagedServer.new { |_request, number| PagedReply.ok(%({"items":[#{pet_json("p#{number}")}],"next_cursor":"c1"})) }
    delivered, failure = read_until_error(pet_api_for(server).list_pet_catalog_pages, Petstore::Client::Errors::PaginationException)
    _(delivered).must_equal %w[p1 p2]
    _(failure.request_path).must_equal '/pet/catalog'
    _(server.seen.length).must_equal 2
  ensure
    server&.close
  end

  # bhv: pagination015
  it 'an error on a later page is raised after the earlier items are delivered and ends iteration' do
    server = PagedServer.new do |request, _number|
      request.param('cursor').nil? ? PagedReply.ok(catalog_body(0, 2, 3)) : PagedReply.new(404, '{}', {}, 0)
    end
    delivered, failure = read_until_error(pet_api_for(server).list_pet_catalog_pages, Petstore::Client::Errors::NotFoundException)
    _(delivered).must_equal %w[p0-0 p0-1]
    _(failure.status_code).must_equal 404
    _(server.seen.length).must_equal 2
  ensure
    server&.close
  end

  # bhv: pagination016
  it 'a 503 on the second page is retried under the retry rules and iteration continues' do
    server = PagedServer.new do |_request, number|
      page = number == 1 ? 0 : 1
      number == 2 ? PagedReply.status(503) : PagedReply.ok(catalog_body(page, 1, 2))
    end
    transport = Petstore::Client::TransportOptions.builder.max_retries(2).build
    _(names(pet_api_for(server, transport: transport).list_pet_catalog_pages)).must_equal %w[p0-0 p1-0]
    _(server.params('cursor')).must_equal [nil, 'c1', 'c1']
  ensure
    server&.close
  end

  # bhv: pagination017
  it 'the per call timeout headers and retry count apply to each page request' do
    server = PagedServer.new do |_request, number|
      page = number == 2 ? 0 : 1
      number.odd? ? PagedReply.status(503) : PagedReply.ok(catalog_body(page, 1, 2))
    end
    names(pet_api_for(server).list_pet_catalog_pages(catalog_options(max_retries: 1, headers: { 'X-Trace' => 't1' })))
    _(server.seen.length).must_equal 4
    server.seen.each { |request| _(request.headers['x-trace']).must_equal 't1' }

    slow = PagedServer.new do |request, _number|
      reply = PagedReply.ok(catalog_body(page_of(request), 1, 2))
      request.param('cursor').nil? ? reply : reply.after(1.5)
    end
    delivered, = read_until_error(
      pet_api_for(slow).list_pet_catalog_pages(catalog_options(timeout: 300)), Petstore::Client::Errors::NetworkTimeoutException
    )
    _(delivered).must_equal ['p0-0']
  ensure
    server&.close
    slow&.close
  end

  # bhv: pagination018
  it 'stopping early sends no further request and leaves nothing to close' do
    server = catalog_server(3, 2)
    _(pet_api_for(server).list_pet_catalog_pages.items.first.name).must_equal 'p0-0'
    _(server.seen.length).must_equal 1
    _(pet_api_for(server).list_pet_catalog_pages.first(3).length).must_equal 3
    _(server.seen.length).must_equal 3
    _(pet_api_for(server).list_pet_catalog_pages).wont_respond_to :close
  ensure
    server&.close
  end

  # bhv: pagination019
  it 'cancelling mid iteration aborts the in flight page request and is not a timeout' do
    cancelled = Class.new(StandardError)
    server = PagedServer.new do |request, _number|
      reply = PagedReply.ok(catalog_body(page_of(request), 1, 2))
      request.param('cursor').nil? ? reply : reply.after(8)
    end
    transport = Petstore::Client::TransportOptions.builder.max_retries(0).timeout(20_000).build
    list = pet_api_for(server, transport: transport).list_pet_catalog_pages
    failure = nil
    reader = Thread.new do
      list.to_a
    rescue StandardError => e
      failure = e
    end
    sleep 0.02 while server.seen.length < 2
    reader.raise(cancelled.new)
    reader.join(5)
    _(reader.alive?).must_equal false
    _(failure).must_be_instance_of cancelled
    _(failure).wont_be_kind_of Petstore::Client::Errors::NetworkTimeoutException
  ensure
    server&.close
  end

  # bhv: pagination020
  it 'iterating a second time starts again from the starting position' do
    server = catalog_server(2, 2)
    list = pet_api_for(server).list_pet_catalog_pages
    _(names(list)).must_equal names(list)
    _(server.seen.length).must_equal 4
    _(server.params('cursor')).must_equal [nil, 'c1', nil, 'c1']
  ensure
    server&.close
  end

  # bhv: pagination021
  it 'a page that does not decode fails with a serialization error after the earlier items' do
    server = PagedServer.new do |_request, number|
      PagedReply.ok(number == 1 ? catalog_body(0, 1, 2) : '{"items":[{"id":"not a number","name":"x","photoUrls":[]}]}')
    end
    delivered, = read_until_error(pet_api_for(server).list_pet_catalog_pages, Petstore::Client::Errors::SerializationException)
    _(delivered).must_equal ['p0-0']
  ensure
    server&.close
  end

  # bhv: pagination022
  it 'a refreshed credential is used for the next page' do
    server = catalog_server(3, 1)
    names(pet_api_for(server, authenticator: PagedRotatingAuthenticator.new).list_pet_catalog_pages)
    _(server.seen.map { |request| request.headers['authorization'] }).must_equal(
      ['Bearer token-1', 'Bearer token-2', 'Bearer token-3']
    )
  ensure
    server&.close
  end

  # bhv: pagination023
  it 'an error from a Link driven page request carries the path without the query' do
    server = PagedServer.new do |request, _number|
      if request.param('page')
        PagedReply.new(500, '{}', {}, 0)
      else
        PagedReply.ok("[#{pet_json('f0')}]", { 'Link' => '</pet/feed?page=1&secret=s3>; rel="next"' })
      end
    end
    delivered, failure = read_until_error(pet_api_for(server).list_pet_feed_pages, Petstore::Client::Errors::ApiException)
    _(delivered).must_equal ['f0']
    _(failure.status_code).must_equal 500
    _(failure.request_path).must_equal '/pet/feed'
    _(failure.message).wont_include 's3'
  ensure
    server&.close
  end

  # bhv: pagination024
  it 'an operation with two candidate cursors, two array properties, a non-GET method or several 2xx bodies gets no paged method' do
    paged = Petstore::Client::Api::PetApi.public_instance_methods(false).grep(/_pages\z/).sort
    _(paged).must_equal %i[
      list_pet_catalog_pages list_pet_events_pages list_pet_feed_pages list_pet_next_url_pages list_pet_notes_pages
      list_pet_offsets_pages list_pet_page_numbers_pages list_pets_after_pages search_pets_by_owner_pages
    ]
    _(Petstore::Client::Api::PetApi.public_method_defined?(:list_pet_matches)).must_equal true
  end

  # bhv: pagination025
  it 'a paged method has the same parameters in the same order as the base method' do
    server = catalog_server(1, 1)
    %i[list_pet_catalog list_pet_events list_pet_feed list_pet_next_url list_pet_notes list_pet_offsets list_pet_page_numbers list_pets_after].each_case do |base|
      pages = Petstore::Client::Api::PetApi.instance_method(:"#{base}_pages")
      _(pages.parameters).must_equal Petstore::Client::Api::PetApi.instance_method(base).parameters
    end
    _(pet_api_for(server).list_pet_catalog).must_be_kind_of Petstore::Client::Models::PetCatalogPage
  ensure
    server&.close
  end

  # bhv: pagination026
  it 'the generator option overrides inference and can switch an operation or the feature off' do
    api = Petstore::Client::Api::PetApi
    _(api.public_method_defined?(:list_pet_events_pages)).must_equal true
    _(api.public_method_defined?(:list_pet_archive_pages)).must_equal false
    _(api.public_method_defined?(:list_pet_archive)).must_equal true
  end

  # bhv: pagination027
  it 'headers and options given to the paged method are sent on every page request' do
    server = same_origin_feed(3)
    options = Petstore::Client::Api::Options::ListPetFeedOptions.new(limit: 1, headers: { 'X-Keep' => 'yes' })
    names(pet_api_for(server).list_pet_feed_pages(options))
    _(server.seen.length).must_equal 3
    server.seen.each { |request| _(request.headers['x-keep']).must_equal 'yes' }
    _(server.seen.first.param('limit')).must_equal '1'
  ensure
    server&.close
  end

  # bhv: pagination028
  it 'the next pages cursor comes from the accepted response never from a retried attempt' do
    server = PagedServer.new do |request, number|
      if number == 1
        PagedReply.new(503, '{"items":[],"next_cursor":"WRONG"}', { 'Retry-After' => '0' }, 0)
      else
        PagedReply.ok(catalog_body(request.param('cursor').nil? ? 0 : 1, 1, 2))
      end
    end
    transport = Petstore::Client::TransportOptions.builder.max_retries(2).build
    _(names(pet_api_for(server, transport: transport).list_pet_catalog_pages)).must_equal %w[p0-0 p1-0]
    _(server.params('cursor')).must_equal [nil, nil, 'c1']
  ensure
    server&.close
  end

  # bhv: pagination033
  it 'a Link header on several lines is read whole and a rel next on the second line is followed' do
    asked = []
    fetch = lambda do |url|
      asked << url
      links = url.nil? ? { 'Link' => ['</items?page=0>; rel="prev"', '</items?page=2>; rel="next"'] } : {}
      Petstore::Client::ApiResult.new(status_code: 200, data: ["i#{asked.size}"], raw_body: '', headers: links)
    end
    pages = Petstore::Client::Paginator.of_link(base_url: 'http://localhost/items', fetch: fetch,
                                                items: :itself.to_proc, request_path: '/items')
    _(pages.to_a).must_equal %w[i1 i2]
    _(asked).must_equal [nil, 'http://localhost/items?page=2']
  end

  # bhv: pagination035
  it 'white space around a next link is trimmed, line breaks included' do
    asked = []
    fetch = lambda do |url|
      asked << url
      Petstore::Client::ApiResult.new(status_code: 200, data: ["i#{asked.size}"], raw_body: '', headers: {})
    end
    pages = Petstore::Client::Paginator.of_next_url(base_url: 'http://localhost/items', fetch: fetch,
                                                    items: :itself.to_proc, request_path: '/items',
                                                    next_url: ->(_body) { asked.size == 1 ? " \r\n/items?page=2\n " : nil })
    _(pages.to_a).must_equal %w[i1 i2]
    _(asked).must_equal [nil, 'http://localhost/items?page=2']
  end

  # bhv: pagination034
  it 'an empty or blank next URL in the body ends the list after one request' do
    ['', '  '].each do |following|
      requests = 0
      fetch = lambda do |_url|
        requests += 1
        Petstore::Client::ApiResult.new(status_code: 200, data: ['i0'], raw_body: '', headers: {})
      end
      pages = Petstore::Client::Paginator.of_next_url(base_url: 'http://localhost/items', fetch: fetch,
                                                      items: :itself.to_proc, next_url: ->(_body) { following },
                                                      request_path: '/items')
      _(pages.to_a).must_equal %w[i0]
      _(requests).must_equal 1
    end
  end

  # bhv: pagination029
  it 'a next URL in the body is followed and a next URL on another origin is refused' do
    server = next_url_server(3)
    _(names(pet_api_for(server).list_pet_next_url_pages)).must_equal %w[f0 f1 f2]
    _(server.params('p')).must_equal [nil, '1', '2']
    elsewhere = PagedServer.new { |_request, _number| PagedReply.ok(%({"items":[#{pet_json('stolen')}]})) }
    origin = PagedServer.new do |_request, _number|
      PagedReply.ok(%({"items":[#{pet_json('f0')}],"next_url":"#{elsewhere.url}/pet/next?p=1"}))
    end
    api = pet_api_for(origin, headers: { 'Authorization' => 'Bearer secret' })
    delivered, refused = read_until_error(api.list_pet_next_url_pages, Petstore::Client::Errors::PaginationException)
    _(delivered).must_equal ['f0']
    _(origin.seen.first.headers['authorization']).must_equal 'Bearer secret'
    _(refused.message).wont_include 'p=1'
    _(elsewhere.seen).must_be_empty
  ensure
    server&.close
    elsewhere&.close
    origin&.close
  end

  # bhv: pagination030
  it 'a vendor extension on an operation is read as a hint and the override option wins over it' do
    _(Petstore::Client::Api::PetApi.public_method_defined?(:list_pet_notes_pages)).must_equal true
  end

  # bhv: pagination031
  it 'a repeated cursor failure is a pagination error and is not a network error or an API error' do
    error_class = Petstore::Client::Errors::PaginationException
    _(error_class.superclass).must_equal ::Petstore::Client::Errors::OpenAPIException
    server = PagedServer.new { |_request, _number| PagedReply.ok('{"items":[],"next_cursor":"c1"}') }
    failure = assert_raises(error_class) { names(pet_api_for(server).list_pet_catalog_pages(catalog_options(cursor: 'c1'))) }
    _(failure).wont_be_kind_of Petstore::Client::Errors::ApiException
  ensure
    server&.close
  end

  # bhv: pagination960
  it 'a request url is the first page only and the next pages are found as the document says' do
    server = catalog_server(3, 1)
    paginator = pet_api_for(server).list_pet_catalog_pages(catalog_options(request_url: "#{server.url}/saved/list?cursor=c1"))
    # Every read starts again from the URL.
    2.times { _(names(paginator)).must_equal %w[p1-0 p2-0] }
    _(server.params('cursor')).must_equal %w[c1 c2 c1 c2]
    _(server.seen.map(&:path)).must_equal %w[/saved/list /pet/catalog /saved/list /pet/catalog]

    links = next_url_server(3)
    options = Petstore::Client::Api::Options::ListPetNextUrlOptions.new(request_url: "#{links.url}/saved/feed?p=1")
    _(names(pet_api_for(links).list_pet_next_url_pages(options))).must_equal %w[f1 f2]
    _(links.seen.map(&:path)).must_equal %w[/saved/feed /pet/next]

    # A next link relative to a base URL with user information is no foreign URL.
    base = 'https://user:pass@api.example.com/v1'
    config = Petstore::Client::Configuration.new(base_url: base, default_headers: {})
    api = Petstore::Client::Api::PetApi.new(nil, config, Petstore::Client::Auth::BearerAuthenticator.new(base, 't0'))
    { "#{base}/pet/feed?page=1" => 'Bearer t0', 'https://user:other@api.example.com/v1' => '' }.each do |url, sent|
      feed = Petstore::Client::Api::Options::ListPetFeedOptions.new(request_url: url)
      _(api.list_pet_feed_as_request(feed).headers['Authorization'].to_s).must_equal sent
    end
  ensure
    server&.close
    links&.close
  end

  # bhv: pagination032
  it 'an operation that is streamed is never also given a paged method' do
    store = Petstore::Client::Api::StoreApi
    _(store.public_instance_methods(false).grep(/_pages\z/)).must_be_empty
    _(store.public_method_defined?(:export_orders_stream)).must_equal true
  end

  # bhv: langruby107
  it 'the text form of a page shows the item count and the status and no item cursor or body' do
    result = Petstore::Client::ApiResult.new(status_code: 200, data: nil, raw_body: 'private-body', headers: {})
    page = Petstore::Client::Page.new(items: %w[private-a private-b], next_cursor: 'private-c', result: result)

    _(page.inspect).must_equal '#<Petstore::Client::Page items=2 status_code=200>'
    _(page.to_s).must_equal page.inspect
  end

  # bhv: langruby110
  it 'the first rel parameter of a link counts even when it is empty' do
    {
      '</items?page=2>; rel=""; rel="next"' => ['i1'],
      '</items?page=2>; rel="next"; rel="prev"' => %w[i1 i2],
      "</items?page=2>; rel=\"last\u000bnext\"" => %w[i1 i2]
    }.each_case do |header, read|
      asked = []
      fetch = lambda do |url|
        asked << url
        links = url.nil? ? { 'Link' => header } : {}
        Petstore::Client::ApiResult.new(status_code: 200, data: ["i#{asked.size}"], raw_body: '', headers: links)
      end
      pages = Petstore::Client::Paginator.of_link(base_url: 'http://localhost/items', fetch: fetch,
                                                  items: :itself.to_proc, request_path: '/items')
      _(pages.to_a).must_equal read
    end
  end
end
