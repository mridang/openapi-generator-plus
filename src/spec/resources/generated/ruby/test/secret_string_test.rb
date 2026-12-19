# frozen_string_literal: true

require 'test_helper'
require 'petstore/client/secret_string'

describe Petstore::Client::SecretString do
  parallelize_me!

  it 'prints the placeholder in every default text form' do
    secret = Petstore::Client::SecretString.new('hunter2')
    _(secret.to_s).must_equal '***'
    _(secret.to_s).must_equal '***'
    _(secret.inspect).wont_include 'hunter2'
    _([secret].inspect).wont_include 'hunter2'
    _(secret.to_json).must_equal '"***"'
  end

  it 'reveals the value only through the accessor' do
    _(Petstore::Client::SecretString.new('hunter2').expose).must_equal 'hunter2'
  end

  it 'compares the values' do
    secret = Petstore::Client::SecretString
    _(secret.new('a')).must_equal secret.new('a')
    _(secret.new('a').hash).must_equal secret.new('a').hash
    _(secret.new('a')).wont_equal secret.new('b')
  end

  it 'refuses a value that is not a string' do
    _ { Petstore::Client::SecretString.public_send(:new, nil) }.must_raise TypeError
  end
end
