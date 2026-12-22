# frozen_string_literal: true

require 'test_helper'

describe Petstore::Client::CallHook do
  parallelize_me!

  let(:clock) { FakeClock.new(1000.0) }

  let(:info) do
    Petstore::Client::CallInfo.new(
      operation_id: 'getItem', http_method: 'GET', url_template: '/items/{id}',
      url: 'https://api.example.com/items/7', server_address: 'api.example.com', clock: clock
    )
  end

  let(:outcome) do
    Petstore::Client::CallOutcome.new(
      status_code: 200, headers: Petstore::Client::ResponseHeaders.new, error: nil, duration: ISO8601::Duration.new('PT0.25S')
    )
  end

  # bhv: hooks020
  it 'chained hooks start in order finish their observers in reverse and skip a no op hook' do
    log = [] # : Array[String]
    first = RecordingCallHook.new('first', log)
    second = RecordingCallHook.new('second', log)
    third = RecordingCallHook.new('third', log)

    observer = Petstore::Client::CallHook.chain(first, second, third).start(info, {})
    observer.finish(outcome)

    _(log).must_equal ['start first', 'start second', 'start third', 'finish third', 'finish second', 'finish first']

    skipped = [] # : Array[String]
    last = RecordingCallHook.new('last', skipped)
    headers = {} # : Hash[String, String]

    observer = Petstore::Client::CallHook.chain(SilentCallHook.new, last).start(info, headers)
    observer.finish(outcome)

    _(skipped).must_equal ['start last', 'finish last']
  end

  # bhv: hooks025
  it 'a later hook that refuses the call finishes the observers already started and the caller gets its error' do
    log = [] # : Array[String]
    first = RecordingCallHook.new('first', log)
    second = RecordingCallHook.new('second', log)
    refusal = RuntimeError.new('refused')
    refusing = RecordingCallHook.new('refusing') { |_headers| raise refusal }

    caught = _ { Petstore::Client::CallHook.chain(first, second, refusing).start(info, {}) }.must_raise RuntimeError

    _(caught).must_be_same_as refusal
    _(log).must_equal ['start first', 'start second', 'finish second', 'finish first']
    told = first.outcomes.fetch(0)
    _([told.status_code, told.headers, told.error]).must_equal [0, nil, refusal]
    _(told.duration.to_seconds).must_equal 0
  end

  # bhv: hooks024
  it 'a hook sees the headers as edited by the hooks before it' do
    first = RecordingCallHook.new { |headers| headers['X-First'] = '1' }
    second = RecordingCallHook.new

    Petstore::Client::CallHook.chain(first, second).start(info, {})

    _(second.seen_headers).must_equal [{ 'X-First' => '1' }]
  end

  # bhv: langruby022
  it 'every observer in a call hook chain runs even when one of them fails' do
    after = RecordingCallHook.new('after')

    Petstore::Client::CallHook.chain(after, FailingFinishCallHook.new).start(info, {}).finish(outcome)

    _(after.outcomes).must_equal [outcome]
  end

  # bhv: langruby023
  it 'the values describing a call are exposed as frozen values' do
    _(info.operation_id).must_equal 'getItem'
    _(info.http_method).must_equal 'GET'
    _(info.url_template).must_equal '/items/{id}'
    _(info.url).must_equal 'https://api.example.com/items/7'
    _(info.server_address).must_equal 'api.example.com'
    _(info.clock).must_be_same_as clock
    _(info).must_be :frozen?
    _(outcome.status_code).must_equal 200
    _(outcome.headers.to_h).must_equal({})
    _(outcome.error).must_be_nil
    _(outcome.duration.to_seconds.to_f).must_be_close_to 0.25, 1e-9
    _(outcome).must_be :frozen?
  end
end
