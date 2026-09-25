#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// G. Variables
def workspace                                           // This will defined in the node context
def parsing_rule
def checkout_to
def clone_timeout_minutes = 20
def cleanup_ws = true
String properties_file = "${env.JOB_BASE_NAME}.properties"

// Consts
def myTrue = 'true'
def space_char = ' '
// These values probably will change through the time, so using lists here will improve the situation...
def China_swl_chars_upper = ['I']
def EU_swl_chars_upper = ['H', 'J']
def all = 'all'

// Nodes
def build_node = 'conmod_baseline_build && dsu16 && conmod'
//String metrics_node = util.metrics_node
//def windows_node = 'release_plan'
//def packing_node = 'dsu16'

// Git - conmod-cm
def conmod_cm_branch = params.CM_BRANCH ? params.CM_BRANCH : 'master'
def conmod_cm_remote = 'buic-scm:p1/project/common/conmod-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Environment
String stash_name = 'build-properties'
String smoke_test_jobname = 'HTP-CONMOD-SYSINT-SMOKE-TEST'

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'RELEASE_ID=' + params.RELEASE_ID,
    'BASELINE_VERSION=' + params.BASELINE_VERSION,
    'REPRODUCTION=' + params.REPRODUCTION,
    'TRIGGER_NOTIFICATIONS=' + params.TRIGGER_NOTIFICATIONS,
    'SMOKE_TEST=' + params.SMOKE_TEST,
    'SEND_TO=' + params.SEND_TO,
    'BUILD_NOTES=' + params.BUILD_NOTES,
    'SWL_BUNDLES=' + params.SWL_BUNDLES,
    'FLAVOR=' + params.FLAVOR,
/* From gerrit trigger*/
/* From script */
]

/* Main Execution */
node(build_node) {
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers/conmod-cm"
    parsing_rule = "${checkout_to}/config/parsing/sdk"

    deleteDir()   /* Cleaning for Next Execution */

    sh "touch ${workspace}/$properties_file"
    env_list.add('WORKSPACE=' + workspace)

    try {
        timestamps {
            checkout([
                $class: 'GitSCM',
                branches: [[name: "${conmod_cm_branch}"]],
                userRemoteConfigs: [[url: "${conmod_cm_remote}",
                credentialsId: "${credentials}"]],
                extensions: [[
                    $class: 'CloneOption',
                    depth: 0, noTags: true,
                    reference: '',
                    shallow: true,
                    timeout: clone_timeout_minutes
                    ],
                    [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]
                ],
            ])

            /***********************************************/
            stage_name = 'Reproduction_check'
            /***********************************************/
            stage("${stage_name}")
            {
                if (params.REPRODUCTION) {
                    sh("bash ${checkout_to}/utils/reproduction.sh ${workspace} ${BASELINE_VERSION}")
                    util.saveEnvironment(workspace, properties_file, stash_name)
                }
            } /* End of stage */

            /***********************************************/
            stage_name = 'Swl_bundle generation'
            /***********************************************/
            stage("${stage_name}")
            {
                sh("bash ${checkout_to}/swl/swl-test_generation.sh \
${workspace} ${BASELINE_VERSION} ${RELEASE_ID} '${SWL_BUNDLES}' ${FLAVOR}")
                util.saveEnvironment(workspace, properties_file, stash_name)
            } /* End of stage */

            /***********************************************/
            stage_name = 'Smoke Test'
            /***********************************************/
            stage("${stage_name}")
            {
                /* Smoke Test Trigger */
                // for now execute an smoke test for the first EU('X/H') SWL bundle!
                // ignore china('Y/I') bundles and addition H bundles for now
                if (env.SMOKE_TEST == myTrue) {
                    def SWL_BUNDLES_LIST = []
                    if (env.SWL_BUNDLES != all) {
                        SWL_BUNDLES_TMP_LIST = env.SWL_BUNDLES.split(space_char)
                        for (i in 0..<SWL_BUNDLES_TMP_LIST.size()) {
                            trimmed_elem = SWL_BUNDLES_TMP_LIST[i].trim()
                            if (trimmed_elem != '') {
                                SWL_BUNDLES_LIST.add(trimmed_elem)
                            }
                        }
                    } else {
                        SWL_BUNDLES_LIST = sh("bash ${checkout_to}/swl/get_all_swl_bundles.sh \
    '${workspace}' '${RELEASE_ID}'")
                        SWL_BUNDLES_LIST = SWL_BUNDLES_LIST.split(space_char)
                    }
                    // get first 'H' bundle name
                    def SWL_FIRST_EU = null
                    for (i in 0..<SWL_BUNDLES_LIST.size()) {
                        for (EU_swl_char_upper in EU_swl_chars_upper) {
                            if (SWL_BUNDLES_LIST[i].toUpperCase().startsWith(EU_swl_char_upper)) {
                                SWL_FIRST_EU = SWL_BUNDLES_LIST[i]
                                break
                            }
                        }
                        if (SWL_FIRST_EU != null) {
                            break
                        }
                    }
                    def SWL_FIRST_CH = null
                    for (i in 0..<SWL_BUNDLES_LIST.size()) {
                        for (China_swl_char_upper in China_swl_chars_upper) {
                            if (SWL_BUNDLES_LIST[i].toUpperCase().startsWith(China_swl_char_upper)) {
                                SWL_FIRST_CH = SWL_BUNDLES_LIST[i]
                                break
                            }
                        }
                        if (SWL_FIRST_CH != null) {
                            break
                        }
                    }

                    if (SWL_FIRST_EU != null) {
                        echo "Starting SMOKE TEST with ${SWL_FIRST_EU}!"
                        parameter_list = [
                            string(name: 'release_label', value: env.BASELINE_VERSION), /* conmod-sa515m-3.4.0.0 */
                            string(name: 'int_release', value: env.RELEASE_ID),         /* conmod-sa515m-3.y */
                            string(name: 'SWL_BUNDLE', value: SWL_FIRST_EU),
                        ]
                        echo "> Smoke Test Jobname: '${smoke_test_jobname}' > ${parameter_list}"
                        build job: smoke_test_jobname,
                        wait: false,
                        parameters: parameter_list
                    }
                    if (SWL_FIRST_CH != null) {
                        echo 'WARNING: no tests for china SWL bundles implemented yet!'
                        echo "         tests skipped for '${SWL_FIRST_CH}'!!!"
                    }
                } /* End of Smoke Test Trigger */
            } /* End of stage */

            /***********************************************/
            stage_name = 'Internal_Notification'
            /***********************************************/
            stage("${stage_name}")
            {
                if (params.TRIGGER_NOTIFICATIONS) {
                    sh("python3 ${checkout_to}/artifacts/conmod_artifacts_notification.py \
'${BASELINE_VERSION}' '${RELEASE_ID}' '${SEND_TO}'")
                    util.saveEnvironment(workspace, properties_file, stash_name)
                }
            } /* End of stage */
        }
    } catch (err) {
        def strwr = new StringWriter()
        def priwr = new PrintWriter(strwr)
        err.printStackTrace(priwr)
        echo strwr.toString()
        currentBuild.result = 'FAILURE'
        env_list = util.updateList("BUILD_NOTES=Failed_on_${stage_name}", env_list)
        cleanup_ws = false
    } finally {
        util.saveEnvironment(workspace, properties_file, stash_name)
        env_list = util.updateEnvironment(stash_name, properties_file, env_list)
        withEnv(env_list) {
            currentBuild.description = "${env.BASELINE_VERSION}"
            step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, \
                          unstableOnWarning: true, useProjectRule: true])
        } /* withEnv */

        if (cleanup_ws) {
            deleteDir()   /* Cleaning for Next Execution */
        }
    } /* finally */
} /* node */
/* End Main Execution */
