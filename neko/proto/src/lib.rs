mod proto {
    use serde::{Deserialize, Serialize};
    use std::fmt;

    #[derive(Debug)]
    pub struct Error(String);

    impl fmt::Display for Error {
        fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
            write!(f, "proto codec failed: {}", self.0)
        }
    }
    impl std::error::Error for Error {}

    impl From<postcard::Error> for Error {
        fn from(e: postcard::Error) -> Self {
            Error(e.to_string())
        }
    }

    #[derive(Clone, Debug, PartialEq, Default, Serialize, Deserialize)]
    pub struct FeatureEntry {
        pub id: i32,
        pub value: u64,
    }

    #[derive(Clone, Debug, PartialEq, Default, Serialize, Deserialize)]
    pub struct FeatureStore {
        pub entries: Vec<FeatureEntry>,
        pub total: u32,
    }

    #[derive(Clone, Debug, PartialEq, Default, Serialize, Deserialize)]
    pub struct ProfileEntry {
        pub uid: u32,
        pub root_uid: u32,
        pub caps: u64,
        pub ns: i32,
        pub domain: String,
    }

    #[derive(Clone, Debug, PartialEq, Default, Serialize, Deserialize)]
    pub struct ProfileStore {
        pub entries: Vec<ProfileEntry>,
        pub total: u32,
    }

    impl FeatureEntry {
        pub fn to_bytes(&self) -> Vec<u8> {
            postcard::to_allocvec(self).expect("postcard serialize FeatureEntry")
        }
        pub fn from_bytes(bytes: &[u8]) -> Result<Self, Error> {
            Ok(postcard::from_bytes(bytes)?)
        }
    }

    impl FeatureStore {
        pub fn to_bytes(&self) -> Vec<u8> {
            postcard::to_allocvec(self).expect("postcard serialize FeatureStore")
        }
        pub fn from_bytes(bytes: &[u8]) -> Result<Self, Error> {
            Ok(postcard::from_bytes(bytes)?)
        }
    }

    impl ProfileEntry {
        pub fn to_bytes(&self) -> Vec<u8> {
            postcard::to_allocvec(self).expect("postcard serialize ProfileEntry")
        }
        pub fn from_bytes(bytes: &[u8]) -> Result<Self, Error> {
            Ok(postcard::from_bytes(bytes)?)
        }
    }

    impl ProfileStore {
        pub fn to_bytes(&self) -> Vec<u8> {
            postcard::to_allocvec(self).expect("postcard serialize ProfileStore")
        }
        pub fn from_bytes(bytes: &[u8]) -> Result<Self, Error> {
            Ok(postcard::from_bytes(bytes)?)
        }
    }
}

pub use proto::*;
