# frozen_string_literal: true

require 'test_helper'
require 'petstore/client/secret_string'

describe Petstore::Client::SecretString do
  parallelize_me!

  # bhv: secretstring001
  it 'every default text form prints the placeholder and never the value' do
    secret = Petstore::Client::SecretString.new('hunter2')
    _(secret.to_s).must_equal '***'
    _("#{secret}").must_equal '***'
    _(secret.inspect).wont_include 'hunter2'
    _([secret].inspect).wont_include 'hunter2'
    _(secret.to_json).must_equal '"***"'
  end

  # bhv: langruby103
  it 'refuses to be marshalled so the value is never written' do
    error = _(-> { Marshal.dump(Petstore::Client::SecretString.new('hunter2')) }).must_raise TypeError
    _(error.message).must_equal 'SecretString cannot be marshalled'
  end

  # bhv: secretstring002
  it 'reveals the value only through the accessor' do
    _(Petstore::Client::SecretString.new('hunter2').expose).must_equal 'hunter2'
  end

  # bhv: secretstring003
  it 'two secrets with the same value are equal' do
    secret = Petstore::Client::SecretString
    _(secret.new('a')).must_equal secret.new('a')
    _(secret.new('a').hash).must_equal secret.new('a').hash
    _(secret.new('a')).wont_equal secret.new('b')
  end

  # bhv: secretstring003
  it 'refuses a value that is not a string' do
    _ { Petstore::Client::SecretString.new(nil) }.must_raise TypeError # steep:ignore ArgumentTypeMismatch
  end
end
