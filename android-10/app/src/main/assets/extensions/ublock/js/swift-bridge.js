/*******************************************************************************

    Swift browser bridge for uBlock Origin.

    The Swift app bundles uBlock Origin as a built-in GeckoView extension and
    uses this module to apply its "Off / Balanced / High / Extreme" levels:
    which filter lists are enabled, uBO's dynamic rules (Extreme blocks
    third-party scripts and frames) and the trusted-site list (blocking off).

    The app always sends the full desired state; only differences are applied,
    so filter lists are recompiled only when the selection actually changes.

*******************************************************************************/

import { permanentFirewall, sessionFirewall } from './filtering-engines.js';
import cosmeticFilteringEngine from './cosmetic-filtering.js';
import { filteringBehaviorChanged } from './broadcast.js';
import µb from './background.js';

const NATIVE_APP = 'swift';

let port = null;
let queue = Promise.resolve();

const post = msg => {
    try {
        if ( port !== null ) { port.postMessage(msg); }
    } catch {
    }
};

const normalize = text => text
    .split(/\s*[\n\r]+\s*/)
    .map(s => s.trim())
    .filter(s => s !== '' && s.startsWith('#') === false)
    .sort()
    .join('\n');

const sameSet = (a, b) => {
    if ( a.size !== b.size ) { return false; }
    for ( const k of a ) {
        if ( b.has(k) === false ) { return false; }
    }
    return true;
};

/*
 * Settings tuned for a slow phone. Applied on every connect; only changed
 * values are written.
 *  - Never pause the whole network while filter lists load: on a slow phone a
 *    list reload could leave pages and searches hanging for a long time. The
 *    app waits briefly for uBO at startup instead.
 *  - Ignore generic cosmetic filters: skips scanning every DOM change on busy
 *    pages (YouTube etc.). Network blocking and site-specific hiding still apply.
 *  - Save the fast-start "selfie" 5 s after filters load (default 53 s), so a
 *    quickly closed app doesn't recompile every list on the next launch.
 *  - No list updates on uBO's own timer: rebuilding the filters after an update
 *    keeps uBO busy for a long time on a slow phone, and pages wait for it
 *    meanwhile. The app asks for updates ('update') while it is in the
 *    background instead.
 *  - Swift 3.3.1: no "Disable pre-fetching": it switched off for the whole
 *    engine looking up the addresses of a page's links ahead, fetching the
 *    next page a page asks for, and opening connections ahead (the address
 *    bar's, and a page's that waits for uBO at start). The app turns these on
 *    and off itself (off with Data saver).
 */
const tuneForPhone = ( ) => {
    const us = µb.userSettings;
    if ( us.suspendUntilListsAreLoaded !== false ) {
        µb.changeUserSettings('suspendUntilListsAreLoaded', false);
    }
    if ( us.ignoreGenericCosmeticFilters !== true ) {
        µb.changeUserSettings('ignoreGenericCosmeticFilters', true);
    }
    if ( us.autoUpdate !== false ) {
        µb.changeUserSettings('autoUpdate', false);
    }
    if ( us.prefetchingDisabled !== false ) {
        µb.changeUserSettings('prefetchingDisabled', false);
    }
    const hs = µb.hiddenSettings;
    if ( hs.selfieDelayInSeconds !== 5 ) {
        µb.changeHiddenSettings(Object.assign({}, hs, {
            selfieDelayInSeconds: 5,
        }));
    }
};

/*
 * uBO holds every network request while it (re)loads filter lists: at launch,
 * when the list selection changes and after its automatic list updates. On a
 * slow phone that can take tens of seconds, so pages and searches appear to
 * hang, and if loading never finishes nothing loads until the app's data is
 * cleared. Release held requests after a short moment instead; they are then
 * filtered with whatever is already loaded.
 */
const MAX_SUSPEND_MS = 1500;

const limitNetworkSuspension = ( ) => {
    const net = vAPI.net;
    if ( net instanceof Object === false || net.swiftLimited === true ) { return; }
    net.swiftLimited = true;
    const suspend = net.suspend.bind(net);
    let timer;
    net.suspend = function() {
        suspend();
        clearTimeout(timer);
        timer = setTimeout(( ) => {
            if ( net.suspendDepth !== 0 ) {
                net.unsuspend({ all: true });
            }
        }, MAX_SUSPEND_MS);
    };
    // A suspension that started before this module loaded.
    if ( net.suspendDepth !== 0 ) {
        timer = setTimeout(( ) => {
            if ( net.suspendDepth !== 0 ) {
                net.unsuspend({ all: true });
            }
        }, MAX_SUSPEND_MS);
    }
};

limitNetworkSuspension();

// Whether the session rules hold rules for sites set from incognito tabs (Swift 3.0.1).
let sessionHasIncognito = false;

// uBO 1.77 makes µb.isReadyPromise in start.js (it was made in background.js), and start.js may
// still be loading when this module runs: wait for it to exist, then for uBO to be ready.
const uboReady = ( ) => new Promise(resolve => {
    const check = ( ) => {
        if ( µb.isReadyPromise instanceof Promise ) {
            resolve(µb.isReadyPromise);
        } else {
            setTimeout(check, 50);
        }
    };
    check();
});

const apply = async msg => {
    await uboReady();
    tuneForPhone();
    let reloaded = false;

    if ( Array.isArray(msg.lists) && msg.lists.length !== 0 ) {
        const want = new Set(msg.lists);
        const have = new Set(µb.selectedFilterLists);
        if ( sameSet(want, have) === false ) {
            µb.applyFilterListSelection({ toSelect: Array.from(want) });
            await µb.loadFilterLists();
            reloaded = true;
        }
    }

    if ( typeof msg.rules === 'string' ) {
        // uBO only evaluates dynamic hostname rules in "advanced user" mode.
        if ( /\sblock\s*$/m.test(msg.rules) && µb.userSettings.advancedUserEnabled !== true ) {
            µb.changeUserSettings('advancedUserEnabled', true);
        }
        // Swift 3.0.1: rules for sites set from incognito tabs are in use (session rules) but never
        // saved: the saved (permanent) rules are the "keep" ones.
        const keep = typeof msg.rulesKeep === 'string' ? msg.rulesKeep : msg.rules;
        let changed = false;
        if ( normalize(permanentFirewall.toString()) !== normalize(keep) ) {
            permanentFirewall.fromString(keep);
            sessionFirewall.assign(permanentFirewall);
            µb.savePermanentFirewallRules();
            changed = true;
        }
        const incognito = normalize(keep) !== normalize(msg.rules);
        if ( incognito || sessionHasIncognito ) {
            if ( normalize(sessionFirewall.toString()) !== normalize(msg.rules) ) {
                sessionFirewall.fromString(msg.rules);
                changed = true;
            }
            sessionHasIncognito = incognito;
        }
        if ( changed ) {
            cosmeticFilteringEngine.removeFromSelectorCache('*');
            filteringBehaviorChanged();
        }
    }

    if ( Array.isArray(msg.trusted) ) {
        // uBO 1.77: the trusted sites are held by µb.trustedSites (it was µb.netWhitelist).
        const base = µb.defaultTrustedSiteDirectives || [];
        const directives = base.concat(msg.trusted);
        // Swift 3.0.1: sites trusted from incognito tabs are in use but never saved. uBO saves the
        // list it holds at that moment, so the kept list is put in place and saved first.
        const keep = Array.isArray(msg.trustedKeep) ? base.concat(msg.trustedKeep) : directives;
        const want = normalize(directives.join('\n'));
        const have = normalize(µb.trustedSites.toText());
        if ( want !== have ) {
            µb.trustedSites.fromLines(keep);
            µb.saveWhitelist();
            if ( keep !== directives ) {
                µb.trustedSites.fromLines(directives);
            }
            filteringBehaviorChanged();
        }
    }

    post({ type: 'applied', reloaded });
};

const onMessage = msg => {
    if ( msg instanceof Object === false ) { return; }
    switch ( msg.type ) {
    case 'apply':
        queue = queue.then(( ) => apply(msg)).catch(reason => {
            post({ type: 'log', text: `apply failed: ${reason}` });
        });
        break;
    case 'update':
        uboReady().then(( ) => {
            µb.scheduleAssetUpdater({ now: true, fetchDelay: 100, auto: true });
        });
        break;
    case 'pick':
        // "Block an element" in Swift's menu: uBO's element picker on the tab's page. What the
        // user picks becomes one of "My filters", kept for that site.
        if ( typeof msg.tabId === 'number' ) {
            µb.epickerArgs.mouse = false;
            µb.elementPickerExec(msg.tabId, 0, '', false);
        }
        break;
    default:
        break;
    }
};

const connect = ( ) => {
    try {
        port = browser.runtime.connectNative(NATIVE_APP);
    } catch (reason) {
        console.error('Swift bridge: connectNative failed', reason);
        port = null;
        return;
    }
    port.onMessage.addListener(onMessage);
    port.onDisconnect.addListener(( ) => {
        port = null;
    });
    // Swift 3.2.5: with when this page started (t0, ms since 1970) and how long uBO's own start
    // took ("1234 ms (selfie)" when the filters came from the start-up snapshot), for Swift's log.
    uboReady().then(( ) => {
        post({
            type: 'ready',
            lists: µb.selectedFilterLists,
            t0: vAPI.T0,
            took: µb.supportStats.allReadyAfter || '',
        });
    });
};

connect();
