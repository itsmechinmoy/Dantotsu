package ani.dantotsu.connections.anilist

const val MEDIA_NODE_GRAPHQL_FIELDS = """
          id
          idMal
          isAdult
          status(version: 2)
          chapters
          episodes
          nextAiringEpisode { episode }
          previousAiringEpisode { episode }
          type
          meanScore
          startDate{ year }
          isFavourite
          format
          bannerImage
          countryOfOrigin
          coverImage { large }
          title {
              english
              romaji
              userPreferred
          }
          mediaListEntry {
              progress
              progressVolumes
              private
              score(format: POINT_100)
              status
          }
"""

const val REVIEW_GRAPHQL_FIELDS = """
        id
        mediaId
        mediaType
        summary
        body(asHtml: true, htmlVersion: 2)
        rating
        ratingAmount
        userRating
        score
        private
        siteUrl
        createdAt
        updatedAt
        user {
          id
          name
          bannerImage
          avatar {
            medium
            large
          }
        }
"""


val standardPageInformation = """
  pageInfo {
    total
    perPage
    currentPage
    lastPage
    hasNextPage
  }
""".prepare()

fun String.prepare() = this.trimIndent().replace("\n", " ").replace("""  """, "")

fun characterInformation(includeMediaInfo: Boolean) = """
    id
    name {
      first
      middle
      last
      full
      native
      userPreferred
    }
    image {
      large
      medium
    }
    age
    gender
    height {
      initial {
        metric
        imperial
      }
      min {
        metric
        imperial
      }
      max {
        metric
        imperial
      }
    }
    description
    dateOfBirth {
      year
      month
      day
    }
    ${
    if (includeMediaInfo) """
    media(page: 0,sort:[POPULARITY_DESC,SCORE_DESC]) {
      $standardPageInformation
      edges {
        id
        voiceActors {
          id,
          name {
            userPreferred
          }
          languageV2,
          image {
            medium,
            large
          }
        }
        characterRole
        node {
          id
          idMal
          isAdult
          status(version: 2)
          chapters
          episodes
          nextAiringEpisode { episode }
          previousAiringEpisode { episode }
          type
          meanScore
          isFavourite
          format
          bannerImage
          countryOfOrigin
          coverImage { large }
          title {
              english
              romaji
              userPreferred
          }
          mediaListEntry {
              progress
              progressVolumes
              private
              score(format: POINT_100)
              status
          }
        }
      }
    }""".prepare() else ""
}
""".prepare()

fun studioInformation(page: Int, perPage: Int) = """
    id
    name
    isFavourite
    favourites
    media(page: $page, sort:START_DATE_DESC, perPage: $perPage) {
      $standardPageInformation
      edges {
        id
        node {
$MEDIA_NODE_GRAPHQL_FIELDS
        }
      }
    }
""".prepare()

fun staffInformation(page: Int, perPage: Int) = """
    id
    name {
      first
      middle
      last
      full
      native
      userPreferred
    }
    image {
      large
      medium
    }
    dateOfBirth {
      year
      month
      day
    }
    dateOfDeath {
      year
      month
      day
    }
    age
    yearsActive
    homeTown
    height {
      initial {
        metric
        imperial
      }
      min {
        metric
        imperial
      }
      max {
        metric
        imperial
      }
    }
    description
    staffMedia(page: $page,sort:START_DATE_DESC, perPage: $perPage) {
      $standardPageInformation
      edges {
        staffRole
        id
        node {
$MEDIA_NODE_GRAPHQL_FIELDS
        }
      }
    }
""".prepare()

fun userInformation() = """
    id
    name
    about(asHtml: true, htmlVersion: 2)
    avatar {
      large
      medium
    }
    bannerImage
    isFollowing
    isFollower
    isBlocked
    siteUrl
""".prepare()

fun aniMangaSearch(perPage: Int?) = """
    query (${"$"}page: Int = 1, ${"$"}id: Int, ${"$"}type: MediaType, ${"$"}isAdult: Boolean = false, ${"$"}search: String, ${"$"}format: [MediaFormat], ${"$"}status: MediaStatus, ${"$"}countryOfOrigin: CountryCode, ${"$"}source: MediaSource, ${"$"}season: MediaSeason, ${"$"}seasonYear: Int, ${"$"}year: String, ${"$"}onList: Boolean, ${"$"}yearLesser: FuzzyDateInt, ${"$"}yearGreater: FuzzyDateInt, ${"$"}episodeLesser: Int, ${"$"}episodeGreater: Int, ${"$"}durationLesser: Int, ${"$"}durationGreater: Int, ${"$"}chapterLesser: Int, ${"$"}chapterGreater: Int, ${"$"}volumeLesser: Int, ${"$"}volumeGreater: Int, ${"$"}licensedBy: [String], ${"$"}isLicensed: Boolean, ${"$"}genres: [String], ${"$"}excludedGenres: [String], ${"$"}tags: [String], ${"$"}excludedTags: [String], ${"$"}minimumTagRank: Int, ${"$"}sort: [MediaSort] = [POPULARITY_DESC, SCORE_DESC, START_DATE_DESC]) {
      Page(page: ${"$"}page, perPage: ${perPage ?: 50}) {
        $standardPageInformation
        media(id: ${"$"}id, type: ${"$"}type, season: ${"$"}season, format_in: ${"$"}format, status: ${"$"}status, countryOfOrigin: ${"$"}countryOfOrigin, source: ${"$"}source, search: ${"$"}search, onList: ${"$"}onList, seasonYear: ${"$"}seasonYear, startDate_like: ${"$"}year, startDate_lesser: ${"$"}yearLesser, startDate_greater: ${"$"}yearGreater, episodes_lesser: ${"$"}episodeLesser, episodes_greater: ${"$"}episodeGreater, duration_lesser: ${"$"}durationLesser, duration_greater: ${"$"}durationGreater, chapters_lesser: ${"$"}chapterLesser, chapters_greater: ${"$"}chapterGreater, volumes_lesser: ${"$"}volumeLesser, volumes_greater: ${"$"}volumeGreater, licensedBy_in: ${"$"}licensedBy, isLicensed: ${"$"}isLicensed, genre_in: ${"$"}genres, genre_not_in: ${"$"}excludedGenres, tag_in: ${"$"}tags, tag_not_in: ${"$"}excludedTags, minimumTagRank: ${"$"}minimumTagRank, sort: ${"$"}sort, isAdult: ${"$"}isAdult) {
          ${standardMediaInformation()}
        }
      }
    }
""".prepare()

fun standardMediaInformation() = """
id
idMal
siteUrl
isAdult
status(version: 2)
chapters
episodes
nextAiringEpisode {
  episode
  airingAt
}
previousAiringEpisode {
  episode
}
type
genres
tags {
  name
  isMediaSpoiler
}
meanScore
popularity
favourites
isFavourite
format
bannerImage
countryOfOrigin
coverImage {
  large
  extraLarge
}
title {
  english
  romaji
  userPreferred
}
description
mediaListEntry {
  progress
  progressVolumes
  private
  score(format: POINT_100)
  status
}
""".prepare()

fun fullMediaInformation(id: Int) = """
{
  Media(id: $id) {
    streamingEpisodes {
      title
      thumbnail
      url
      site
    }
    mediaListEntry {
      id
      status
      score(format: POINT_100)
      progress
      progressVolumes
      private
      notes
      repeat
      customLists
      updatedAt
      startedAt {
        year
        month
        day
      }
      completedAt {
        year
        month
        day
      }
    }
    reviews(perPage: 10, sort: ID_DESC) {
      nodes {
$REVIEW_GRAPHQL_FIELDS
      }
    }
    ${standardMediaInformation()}
    source(version: 3)
    duration
    season
    seasonYear
    startDate {
      year
      month
      day
    }
    endDate {
      year
      month
      day
    }
    studios {
      edges {
        isMain
        node {
          id
          name
          isAnimationStudio
          siteUrl
          isFavourite
          favourites
        }
      }
    }
    description
    trailer {
      site
      id
    }
    synonyms
    tags {
      name
      rank
      isMediaSpoiler
    }
    characters(sort: [ROLE, FAVOURITES_DESC], perPage: 25, page: 1) {
      edges {
        role
        name
        voiceActors {
          id
          name {
            first
            middle
            last
            full
            native
            userPreferred
          }
          image {
            large
            medium
          }
          languageV2
        }
        node {
          id
          image {
            medium
          }
          name {
            userPreferred
          }
          isFavourite
        }
      }
    }
    relations {
      edges {
        relationType(version: 3)
        node {
          ${standardMediaInformation()}
        }
      }
    }
    staffPreview: staff(perPage: 8, sort: [RELEVANCE, ID]) {
      edges {
        role
        node {
          id
          image {
            large
            medium
          }
          name {
            userPreferred
          }
        }
      }
    }
    recommendations(sort: RATING_DESC) {
      nodes {
        id
        rating
        userRating
        mediaRecommendation {
          ${standardMediaInformation()}
        }
        user {
          id
          name
        }
      }
    }
    stats {
      scoreDistribution {
        score
        amount
      }
      statusDistribution {
        status
        amount
      }
    }
    rankings {
      id
      rank
      type
      format
      year
      season
      allTime
      context
    }
    externalLinks {
      id
      url
      site
      type
      icon
      color
      language
    }
  }
  Page(page: 1) {
    $standardPageInformation
    mediaList(isFollowing: true, sort: [STATUS], mediaId: $id) {
      id
      status
      score(format: POINT_100)
      progress
      progressVolumes
      user {
        id
        name
        avatar {
          large
          medium
        }
      }
    }
  }
}

""".prepare()
