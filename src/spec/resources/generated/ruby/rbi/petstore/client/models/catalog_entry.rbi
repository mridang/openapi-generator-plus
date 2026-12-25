# typed: true

module Petstore::Client::Models
  module CatalogEntry
    sig { returns(T::Array[Symbol]) }
    def self.openapi_one_of; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.serialize_oneof(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(TrackEntry)) }
    def self.as_track_entry(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.track_entry_variant?(arg0); end

    sig { params(arg0: TrackEntry).returns(TrackEntry) }
    def self.from_track_entry(arg0); end

    sig { params(arg0: T.untyped).returns(T.nilable(EpisodeEntry)) }
    def self.as_episode_entry(arg0); end

    sig { params(arg0: T.untyped).returns(T::Boolean) }
    def self.episode_entry_variant?(arg0); end

    sig { params(arg0: EpisodeEntry).returns(EpisodeEntry) }
    def self.from_episode_entry(arg0); end

    sig { returns(Symbol) }
    def self.openapi_discriminator_name; end

    sig { returns(T::Hash[String, Symbol]) }
    def self.openapi_discriminator_mapping; end

    sig { params(arg0: T.untyped).returns(T.untyped) }
    def self.build(arg0); end
  end
end
