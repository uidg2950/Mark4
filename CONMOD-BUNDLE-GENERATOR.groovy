#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// G. Variables
def workspace                                           // This will defined in the node context
def checkout_to
String parsing_rule = 'subaru'
String properties_file = "${env.JOB_BASE_NAME}.properties"

// Nodes
def build_node = 'conmod_baseline_build && dsu16 && conmod'
String metrics_node = util.metrics_node
def windows_node = 'release_plan'
def packing_node = 'dsu16 && conmod'

// Git - telematics-cm
def devel_branch = params.DEVEL_BRANCH ? params.DEVEL_BRANCH : 'conmod-cm'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Environment
String stash_name = 'build-properties'
def artifacts_jobname = 'CONMOD-ARTIFACTS'

/* Default Releases */
def default_releases = [ 'otp-sa515m-thick-sdk-constructor-3.y', 'conmod-sa515m-sdk-constructor-3.y' ]

/*
*   stream_map:
*       splitted by nodes, probably one day everything will be done on the same
*       machine avoiding the use of multi-purposes build for a single objective
*/
def stream_map = [
    (windows_node):
    [
       'Files_Bundle' : default_releases
    ],
    (packing_node):
    [
        'Release_PKG': default_releases
    ]
]

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'PROJECT=' + params.PROJECT,
    'BASE_VERSION=' + params.BASE_VERSION,
    'CAS_TARGET_HW=' + params.CAS_TARGET_HW,
    'BASELINE_VERSION=' + params.BASELINE_VERSION,
    'PREVIOUS_BASELINE=' + params.PREVIOUS_BASELINE,
    'RELEASE_ID=' + params.RELEASE_ID,
    'ARTIFACTS=' + params.ARTIFACTS,
    'BUILD_NOTES=' + params.BUILD_NOTES,
    'SEND_TO=' + params.SEND_TO,
/* From gerrit trigger*/
/* From script */
]

/* prepare allowed stages */
build_stages = stream_map[build_node]
metrics_stages = stream_map[metrics_node]
windows_stages = stream_map[windows_node]
packing_stages = stream_map[packing_node]

/* Main Execution */
/***********************************************/
stage_name = 'Files_Bundle'
/***********************************************/
node(windows_node) {
    workspace = util.getWorkspace()
    checkout_to = "${workspace}\\telematics-cm"

    deleteDir()   /* Cleaning for Next Execution */

    stage("${stage_name}")

    try {
        timestamps {
            env_list = util.updateList('WORKSPACE=' + workspace, env_list)
            withEnv(env_list)
            {
                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/telematics-cm"]]])
                bat("powershell ${checkout_to}\\windows\\sdk_get_files.ps1 ${env.RELEASE_ID} ${env.BASELINE_VERSION} ${env.PROJECT} ${env.BASE_VERSION} ${env.CAS_TARGET_HW}")
            } /* withEnv */
        } /* timestamp */
    } catch (err) {
        currentBuild.result = 'FAILURE'
        env_list = util.updateList("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    }
} /* windows_node */

/***********************************************/
stage_name = 'Release_PKG'
/***********************************************/
node(packing_node) {
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers"
    stage("${stage_name}")
    parsing_rule_path = "${checkout_to}/config/parsing/${parsing_rule}"

    deleteDir()   /* Cleaning for Next Execution */

    try {
        timestamps {
            env_list = util.updateList('WORKSPACE=' + workspace, env_list)
            withEnv(env_list)
            {
                /* Build framework */
                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])
                /* Execution */
                sh "touch ${workspace}/${properties_file}"
                sh("bash ${checkout_to}/linux/sdk/sdk_zip_bundle.sh ${workspace} ${env.PROJECT} ${env.BASE_VERSION} ${env.CAS_TARGET_HW} ${env.RELEASE_ID} ${env.BASELINE_VERSION} ${JOB_BASE_NAME}")
                util.saveEnvironment(workspace, properties_file, stash_name)
                env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                /* Bundle Trigger */
                if (env.ARTIFACTS == 'true') {
                   parameter_list = [
                      string(name: 'PROJECT', value: env.PROJECT),                              /* otp */
                      string(name: 'BASE_VERSION', value: env.BASE_VERSION),                    /* thick-3.y */
                      string(name: 'CAS_TARGET_HW', value: env.CAS_TARGET_HW),                  /* sa515m */
                      string(name: 'DELIVERY_TYPE', value: 'Engineering Drop'),                 /* Engineering Drop by Default */
                      string(name: 'RELEASE_ID', value: RELEASE_ID.minus('-sdk-constructor')),  /* otp-sa515m-thick-3.y */
                      string(name: 'BASELINE_VERSION', value: env.BASELINE_VERSION),            /* otp-sa515m-thick-3.1.0.0 */
                      string(name: 'PREVIOUS_BASELINE', value: env.PREVIOUS_BASELINE),          /* otp-sa515m-thick-3.0.9.0 */
                      booleanParam(name: 'METAFILES', value: 'true'),                           /* true */
                      booleanParam(name: 'BUILD_ARTIFACTS', value: 'true'),                     /* true */
                      booleanParam(name: 'BUILD_SWL_BUNDLE', value: 'true'),                    /* true */
                      booleanParam(name: 'TRIGGER_WORKAROUNDS', value: 'true'),                 /* true */
                      booleanParam(name: 'TRIGGER_NOTIFICATIONS', value: 'true'),               /* true */
                  ]

                  echo "> Bundle Creator Jobname: '${artifacts_jobname}' > ${parameter_list.toString()}"
                  build job: artifacts_jobname,
                  wait: false,
                  parameters: parameter_list
                } /* End of Bundle Trigger */
            } /* env_list */
        } /* timestamp */
    } catch (err) {
        currentBuild.result = 'FAILURE'
        env_list = util.updateList("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    } finally {
        util.saveEnvironment(workspace, properties_file, stash_name)
        env_list = util.updateEnvironment(stash_name, properties_file, env_list)
        withEnv(env_list) {
            currentBuild.description = "${env.BASELINE_VERSION}"
            step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule_path, unstableOnWarning: true, useProjectRule: true])
        } /* withEnv */
    } /* finally */
}  /* node */
/* End Main Execution */
