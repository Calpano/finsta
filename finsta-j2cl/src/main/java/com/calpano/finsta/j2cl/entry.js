/** The JavaScript entry: publishes the showcase as globalThis.showcase. The name is quoted, so that Closure keeps it. */
goog.module('finsta.entry');

const Showcase = goog.require('finsta.Showcase');

globalThis['showcase'] = () => Showcase.run();
